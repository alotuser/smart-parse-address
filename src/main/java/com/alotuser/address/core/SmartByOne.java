package com.alotuser.address.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

import com.alotuser.address.assets.Address;
import com.alotuser.address.assets.AddressInfo;
import com.alotuser.address.assets.MatchAddress;
import com.alotuser.address.assets.UserInfo;
import com.alotuser.address.util.SpaUtil;

import cn.alotus.core.collection.CollUtil;
import cn.alotus.core.util.ReUtil;
import cn.alotus.core.util.StrUtil;

/**
 * 顺序匹配地址类
 *
 * 与 {@link SmartMatch#matchAddress} 的整串模糊匹配不同，从文本开头按 省→市→区县→街道 逐级向后推进，
 * 每级只认紧接游标位置的地区名，命中的字符数即为得分，可用于判断一段文本是地址还是姓名。
 *
 * @author I6view
 */
public class SmartByOne {

	/** 地址文本净化：仅保留中文/字母/数字/横线 */
	private static final Pattern CLEAN_TEXT_PATTERN = Pattern.compile("[^\u4e00-\u9fa5A-Za-z0-9-]");

	/** 行政区划后缀：用于截出地区简称 */
	private static final Pattern REGION_SUFFIX_PATTERN = Pattern.compile("(?:特别行政区|自治区|自治州|街道|省|市|区|县|镇|乡|盟|旗)$");

	/** 数字：片段含门牌号 */
	private static final Pattern DIGIT_PATTERN = Pattern.compile("[0-9]");

	/** 地址用字：出现即更像地址而不是姓名 */
	private static final String ADDRESS_WORD_CHARS = "省市区县镇乡村路街巷弄号楼栋室院园庄屯组队道段府苑厦厂寺桥口岸坊场城湖湾里";

	/** 门牌单位字：数字片段之后紧跟这些字组成的短片段时并入地址 */
	private static final String ADDRESS_UNIT_CHARS = "号楼栋座室层幢单元户";

	/** 地区简称缓存：省市区街道名 → 去后缀后的名称，避免每次匹配都跑正则 */
	private static final Map<String, String> SHORT_NAME_CACHE = new ConcurrentHashMap<String, String>();

	/**
	 * 顺序匹配地址（用于判断一段文本是姓名还是地址）
	 *
	 * 候选优先取上一级命中地区的子级，上级缺失时回退到全库同级，兼容省略上级的写法。
	 *
	 * @param addressList 地址列表
	 * @param text        待判断文本
	 * @param level       匹配级别。0=仅省 1=省市 2=省市区 null=完整四级
	 * @return 命中信息，getMatchScore() 为顺序命中字符数，0 表示不像地址
	 */
	public AddressInfo matchAddress(List<Address> addressList, String text, Integer level) {

		AddressInfo info = new AddressInfo();
		info.setMatchScore(0);
		if (StrUtil.isBlank(text) || CollUtil.isEmpty(addressList)) {
			return info;
		}

		// 清除特殊字符
		String matchText = ReUtil.replaceAll(text, CLEAN_TEXT_PATTERN, StrUtil.EMPTY);
		int maxLevel = level == null ? 3 : level;
		int position = 0;

		Address province = null;
		Address city = null;
		Address county = null;
		Address street = null;

		// 省
		PrefixMatch match = matchPrefix(matchText, position, addressList);
		if (match != null) {
			province = match.getAddress();
			position += match.getLength();
		}
		// 市
		if (maxLevel >= 1) {
			List<Address> cityCandidates = childrenOf(addressList, province, 1);
			match = matchPrefix(matchText, position, cityCandidates);
			if (match == null) {
				// 文本重复写了已命中的上级名，跳过后再试一次
				position = skipRepeatName(matchText, position, province);
				match = matchPrefix(matchText, position, cityCandidates);
			}
			if (match != null) {
				city = match.getAddress();
				position += match.getLength();
			}
		}
		// 区县：市未命中时只在本省子孙中查找，避免落到外省的区县
		if (maxLevel >= 2) {
			List<Address> countyCandidates;
			if (city != null) {
				countyCandidates = childrenOf(addressList, city, 2);
			} else if (province != null) {
				countyCandidates = new ArrayList<Address>();
				collectLevel(childrenOf(addressList, province, 1), 1, 0, countyCandidates);
			} else {
				countyCandidates = childrenOf(addressList, null, 2);
			}
			match = matchPrefix(matchText, position, countyCandidates);
			if (match == null) {
				position = skipRepeatName(matchText, position, province, city);
				match = matchPrefix(matchText, position, countyCandidates);
			}
			if (match != null) {
				county = match.getAddress();
				position += match.getLength();
			}
		}
		// 街道：按最近的已命中上级取候选，避免跨省市误命中同名街道
		if (maxLevel >= 3) {
			List<Address> streetCandidates;
			if (county != null) {
				streetCandidates = childrenOf(addressList, county, 3);
			} else if (city != null) {
				streetCandidates = new ArrayList<Address>();
				collectLevel(childrenOf(addressList, city, 2), 1, 0, streetCandidates);
			} else if (province != null) {
				streetCandidates = new ArrayList<Address>();
				collectLevel(childrenOf(addressList, province, 1), 2, 0, streetCandidates);
			} else {
				streetCandidates = childrenOf(addressList, null, 3);
			}
			match = matchPrefix(matchText, position, streetCandidates);
			if (match == null) {
				position = skipRepeatName(matchText, position, province, city, county);
				match = matchPrefix(matchText, position, streetCandidates);
			}
			if (match != null) {
				street = match.getAddress();
				position += match.getLength();
			}
		}

		// 命中下级而上级为空时，按 parentId 逐级补全上级
		if (county == null && street != null) {
			county = findParent(addressList, street);
		}
		if (city == null && county != null) {
			city = findParent(addressList, county);
		}
		if (province == null && city != null) {
			province = findParent(addressList, city);
		}

		// 命中任一地区才填充省市区街道，未命中保持空对象
		if (position > 0) {
			setMatchAddressInfo(info, new MatchAddress(province, city, county, street, matchText));
			info.setMatchScore(position);
			// 游标之后剩下的部分即详细地址
			if (position < matchText.length()) {
				info.setAddress(StrUtil.subSuf(matchText, position));
			}
		}
		return info;
	}

	/**
	 * 顺序匹配地址（片段数组版）
	 *
	 * 逐段判断是否属于地址，从首个地址片段向后延伸出地址区间（遇到带数字的门牌片段即闭合），
	 * 区间外的片段拼接为姓名，区间内的片段拼接为地址后整体再做一次顺序匹配。
	 *
	 * @param addressList 地址列表
	 * @param texts       已切分的片段数组
	 * @param level       匹配级别。0=仅省 1=省市 2=省市区 null=完整四级
	 * @return UserInfo：getName() 为识别出的姓名，省市区街道与命中得分在其地址信息里
	 */
	public UserInfo matchUserAddress(List<Address> addressList, String[] texts, Integer level) {

		UserInfo userInfo = new UserInfo();
		userInfo.setMatchScore(0);
		if (texts == null || CollUtil.isEmpty(addressList)) {
			return userInfo;
		}

		// 过滤空片段
		List<String> segments = new ArrayList<String>();
		for (String text : texts) {
			if (StrUtil.isNotBlank(text)) {
				segments.add(text.trim());
			}
		}
		if (segments.isEmpty()) {
			return userInfo;
		}
		// 只有一个片段：整体当地址，不拆姓名
		if (segments.size() == 1) {
			setAddressInfo(userInfo, matchAddress(addressList, segments.get(0), level));
			return userInfo;
		}

		// 找出地址区间的首个片段
		int firstAddress = -1;
		for (int index = 0; index < segments.size(); index++) {
			if (isAddressSegment(addressList, segments.get(index), level)) {
				firstAddress = index;
				break;
			}
		}
		// 一个地址片段都没有：全部当姓名
		if (firstAddress < 0) {
			userInfo.setName(join(segments, 0, segments.size(), StrUtil.EMPTY));
			setAddressInfo(userInfo, matchAddress(addressList, StrUtil.EMPTY, level));
			return userInfo;
		}

		// 地址区间从首个地址片段向后延伸：遇到带数字的门牌片段即闭合，紧跟的纯门牌单位（号/栋/室…）并入地址
		int lastAddress = firstAddress;
		for (int index = firstAddress; index < segments.size(); index++) {
			String segment = segments.get(index);
			if (index > firstAddress && !isAddressSegment(addressList, segment, level)) {
				break;
			}
			lastAddress = index;
			if (DIGIT_PATTERN.matcher(segment).find()) {
				if (index + 1 < segments.size() && isAddressUnit(segments.get(index + 1))) {
					lastAddress = index + 1;
				}
				break;
			}
		}

		// 地址之前的片段拼成姓名；地址在开头时，地址之后的片段拼成姓名
		int nameStart = -1;
		int nameEnd = -1;
		if (firstAddress > 0) {
			nameStart = 0;
			nameEnd = firstAddress;
		} else if (lastAddress < segments.size() - 1) {
			nameStart = lastAddress + 1;
			nameEnd = segments.size();
		}

		// 姓名区间以外的片段拼接为地址
		StringBuilder address = new StringBuilder();
		for (int index = 0; index < segments.size(); index++) {
			if (index >= nameStart && index < nameEnd) {
				continue;
			}
			if (address.length() > 0) {
				address.append(StrUtil.SPACE);
			}
			address.append(segments.get(index));
		}

		setAddressInfo(userInfo, matchAddress(addressList, address.toString(), level));
		if (nameStart >= 0) {
			userInfo.setName(join(segments, nameStart, nameEnd, StrUtil.EMPTY));
		}
		return userInfo;
	}

	/**
	 * 判断片段是否属于地址：顺序命中得分 > 0，或带数字/地址用字/长度超过 4
	 *
	 * @param addressList 地址列表
	 * @param text        待判断片段
	 * @param level       匹配级别
	 * @return true=属于地址
	 */
	private boolean isAddressSegment(List<Address> addressList, String text, Integer level) {
		return looksLikeAddress(text) || scoreOf(addressList, text, level) > 0;
	}

	/**
	 * 拼接指定区间的片段，separator 为空串时直接相连
	 *
	 * @param segments  片段集合
	 * @param from      起始下标（含）
	 * @param to        结束下标（不含）
	 * @param separator 分隔符
	 * @return 拼接结果
	 */
	private String join(List<String> segments, int from, int to, String separator) {
		StringBuilder result = new StringBuilder();
		for (int index = from; index < to; index++) {
			if (result.length() > 0 && StrUtil.isNotEmpty(separator)) {
				result.append(separator);
			}
			result.append(segments.get(index));
		}
		return result.toString();
	}

	/**
	 * 解析用户地址文本，拆出姓名、手机号与省市区地址
	 *
	 * 文本按空白与标点切分后交给片段数组版匹配，姓名在前或在后都能识别。
	 *
	 * @param addressList 地址列表
	 * @param text        原始地址文本
	 * @param level       匹配级别。0=仅省 1=省市 2=省市区 null=完整四级
	 * @return UserInfo：姓名、手机号、省市区街道与命中得分
	 */
	public UserInfo matchUserAddress(List<Address> addressList, String text, Integer level) {

		UserInfo userInfo = new UserInfo();
		if (StrUtil.isBlank(text)) {
			return userInfo;
		}
		// 提取手机号后再按片段拆分
		String mobile = SmartMatch.matchMobile(text);
		if (StrUtil.isNotEmpty(mobile)) {
			text = StrUtil.removeAll(text, mobile);
		}
		UserInfo matched = matchUserAddress(addressList, SpaUtil.split(text), level);
		matched.setMobile(mobile);
		return matched;
	}

	/**
	 * 把地址匹配结果复制到 UserInfo，顺带带上顺序命中得分
	 *
	 * @param userInfo 目标用户信息
	 * @param info     地址匹配结果
	 */
	private void setAddressInfo(UserInfo userInfo, AddressInfo info) {
		userInfo.setAddressInfo(info);
		userInfo.setMatchScore(info.getMatchScore());
	}

	/**
	 * 按 parentId 查上一级地区，用于命中下级时补全上级
	 *
	 * @param addressList 顶级（省）列表
	 * @param child       子级地区
	 * @return 上一级地区，未找到返回 null
	 */
	private Address findParent(List<Address> addressList, Address child) {
		if (child == null || child.getParentId() == null) {
			return null;
		}
		String parentId = String.valueOf(child.getParentId());
		for (Address province : addressList) {
			if (parentId.equals(province.getId())) {
				return province;
			}
			if (CollUtil.isEmpty(province.getChildren())) {
				continue;
			}
			for (Address city : province.getChildren()) {
				if (parentId.equals(city.getId())) {
					return city;
				}
				if (CollUtil.isEmpty(city.getChildren())) {
					continue;
				}
				for (Address county : city.getChildren()) {
					if (parentId.equals(county.getId())) {
						return county;
					}
				}
			}
		}
		return null;
	}

	/**
	 * 判断片段是否为纯门牌单位
	 *
	 * @param text 待判断片段
	 * @return true=纯门牌单位
	 */
	private boolean isAddressUnit(String text) {
		if (StrUtil.isEmpty(text) || text.length() > 2) {
			return false;
		}
		for (int index = 0; index < text.length(); index++) {
			if (ADDRESS_UNIT_CHARS.indexOf(text.charAt(index)) < 0) {
				return false;
			}
		}
		return true;
	}

	/**
	 * 判断片段是否像地址：含数字、含地址用字或长度超过 4
	 *
	 * @param text 待判断片段
	 * @return true=像地址
	 */
	private boolean looksLikeAddress(String text) {
		if (StrUtil.isEmpty(text)) {
			return false;
		}
		if (DIGIT_PATTERN.matcher(text).find()) {
			return true;
		}
		for (int index = 0; index < text.length(); index++) {
			if (ADDRESS_WORD_CHARS.indexOf(text.charAt(index)) >= 0) {
				return true;
			}
		}
		return text.length() > 4;
	}

	/**
	 * 单个片段的顺序命中得分
	 */
	private int scoreOf(List<Address> addressList, String text, Integer level) {
		return matchAddress(addressList, text, level).getMatchScore();
	}

	/**
	 * 从指定位置开始匹配紧接其后的地区名，最长优先
	 *
	 * @param text       已净化的文本
	 * @param from       当前游标位置
	 * @param candidates 本级候选地区
	 * @return 命中结果，未命中返回 null
	 */
	private PrefixMatch matchPrefix(String text, int from, List<Address> candidates) {
		if (from >= text.length() || CollUtil.isEmpty(candidates)) {
			return null;
		}
		String rest = StrUtil.subSuf(text, from);
		char firstChar = rest.charAt(0);
		PrefixMatch best = null;
		for (Address candidate : candidates) {
			String name = candidate.getName();
			if (StrUtil.isEmpty(name)) {
				continue;
			}
			// 首字不同直接跳过，省市区街道各级都靠这一步快速筛掉绝大多数候选
			if (name.charAt(0) != firstChar) {
				continue;
			}
			// 全称命中
			if (rest.startsWith(name)) {
				best = better(best, new PrefixMatch(candidate, name.length()));
				continue;
			}
			// 简称命中
			String shortName = trimRegionSuffix(name);
			if (shortName.length() >= 2 && rest.startsWith(shortName)) {
				best = better(best, new PrefixMatch(candidate, shortName.length()));
			}
		}
		return best;
	}

	/**
	 * 取下一级候选地区：上级已知则取其子级，上级缺失则回退到全库同级
	 *
	 * @param addressList 顶级（省）列表
	 * @param parent      上一级命中的地区，可为 null
	 * @param level       目标层级 1=市 2=区县 3=街道
	 * @return 候选地区列表
	 */
	private List<Address> childrenOf(List<Address> addressList, Address parent, int level) {
		List<Address> result = new ArrayList<Address>();
		if (parent != null) {
			if (parent.getChildren() != null) {
				result.addAll(parent.getChildren());
			}
			return result;
		}
		collectLevel(addressList, level, 0, result);
		return result;
	}

	/**
	 * 递归收集指定层级的全部地区
	 *
	 * @param source  当前层级地区集合
	 * @param target  目标层级
	 * @param current 当前层级
	 * @param result  收集结果
	 */
	private void collectLevel(List<Address> source, int target, int current, List<Address> result) {
		for (Address address : source) {
			if (current == target) {
				result.add(address);
				continue;
			}
			if (address.getChildren() != null) {
				collectLevel(address.getChildren(), target, current + 1, result);
			}
		}
	}

	/**
	 * 跳过多余的上级地区名（文本里重复写了省名、市名等）
	 *
	 * @param text  已净化的文本
	 * @param from  当前游标位置
	 * @param names 已命中的上级地区，可为 null
	 * @return 跳过后的游标位置，未命中任何名字时原样返回
	 */
	private int skipRepeatName(String text, int from, Address... names) {
		if (from >= text.length()) {
			return from;
		}
		String rest = StrUtil.subSuf(text, from);
		for (Address address : names) {
			if (address == null || StrUtil.isEmpty(address.getName())) {
				continue;
			}
			String name = address.getName();
			if (rest.startsWith(name)) {
				return from + name.length();
			}
			// 简称形式，如“重庆”对应“重庆市”
			String shortName = trimRegionSuffix(name);
			if (shortName.length() >= 2 && rest.startsWith(shortName)) {
				return from + shortName.length();
			}
		}
		return from;
	}

	/**
	 * 命中较长的优先
	 */
	private static PrefixMatch better(PrefixMatch current, PrefixMatch candidate) {
		return current == null || candidate.getLength() > current.getLength() ? candidate : current;
	}

	/**
	 * 去掉行政区划后缀，用于匹配简称写法，结果缓存复用
	 */
	private static String trimRegionSuffix(String name) {
		String shortName = SHORT_NAME_CACHE.get(name);
		if (shortName == null) {
			shortName = ReUtil.replaceFirst(REGION_SUFFIX_PATTERN, name, StrUtil.EMPTY);
			SHORT_NAME_CACHE.put(name, shortName);
		}
		return shortName;
	}

	/**
	 * 填充省市区街道与编码
	 */
	private void setMatchAddressInfo(AddressInfo info, MatchAddress matchAddress) {
		info.setProvince(matchAddress.getProvince());
		info.setProvinceCode(matchAddress.getProvinceCode());
		info.setCity(matchAddress.getCity());
		info.setCityCode(matchAddress.getCityCode());
		info.setCounty(matchAddress.getCounty());
		info.setCountyCode(matchAddress.getCountyCode());
		info.setStreet(matchAddress.getStreet());
		info.setStreetCode(matchAddress.getStreetCode());
		info.setAreaId(matchAddress.getAreaId());
	}

	/**
	 * 前缀匹配结果：命中的地区 + 命中字符数
	 */
	private static class PrefixMatch {

		/** 命中的地区 */
		private final Address address;

		/** 命中字符数 */
		private final int length;

		PrefixMatch(Address address, int length) {
			this.address = address;
			this.length = length;
		}

		public Address getAddress() {
			return address;
		}

		public int getLength() {
			return length;
		}
	}
	
	
	/**
	 * 本地测试入口
	 *
	 * @param args 无需参数
	 */
//	public static void main(String[] args) {
//		List<Address> addressList = new com.alotuser.address.data.LocalAddressDataLoader().loadData();
//		SmartByOne smartByOne = new SmartByOne();
//
//	 
//
//		System.out.println("=== 片段数组 ===");
//		String[][] groups = { 
//				{ "张","三", "浙江省杭州市西湖区文三路", "100号" }, 
//				{ "张三", "广东省深圳市南山区科技园南路", "88", "号" },
//				{ "张三", "广东省深圳市南山区科技园南路88号" },
//				
//				{ "李丽", "上海市黄浦区", "南苏州路333号中国东方航空公司" }, 
//				{ "上海市黄浦区", "南苏州路333号" } ,
//				
//				{ "大东庄村2005号", "张三" },
//				{ "张三", "大东庄村2005号" },
//				
//				{ "浙江省杭州市西湖区文三路", "100", "号", "号","号三" }
//				,{ "浙江省杭州市西湖区文三路", "100", "", "","号三" }
//				,{ "浙江省杭州市西湖区文三路", "100","号三" }
//				,{ "浙江省杭州市西湖区文三路", "100","浙江省杭州市西湖区文三路" }
//				,{ "赵大哥", "重庆市","重庆市" ,"巴南区","一品街道重庆市","巴南区","一品镇"}
//				
//		};
//		for (String[] group : groups) {
//			UserInfo userInfo = smartByOne.matchUserAddress(addressList, group, null);
//			System.out.println(String.join("|", group) + " → 姓名=" + userInfo.getName() + " 得分=" + userInfo.getMatchScore() + " 省=" + userInfo.getProvince() + " 市=" + userInfo.getCity() + " 区=" + userInfo.getCounty() + " 剩余=" + userInfo.getAddress());
//		}
//	}

	
	
}
