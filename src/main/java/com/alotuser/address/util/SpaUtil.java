package com.alotuser.address.util;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import com.alotuser.address.assets.AddressInfo;

import cn.alotus.core.util.StrUtil;

/**
 * 地址解析工具类
 * @author I6view
 */
public class SpaUtil {

	/**
	 * 分割规则：
	 * 1. 空白（任意空格） 分割
	 * 2. 指定符号 ,，|、/;；:：\ 分割
	 * 只要匹配任意一个，就切开
	 */
	private static final Pattern SPLIT_PATTERN = Pattern.compile("[\\s,.。，|、/;；:：\\\\]");

	/**
	 * 按空白以及指定符号拆分字符串，自动trim、过滤空白片段
	 * @param address 原始地址字符串
	 * @return 拆分后的数组，无空串
	 */
	public static String[] split(String address) {
		if (StrUtil.isBlank(address)) {
			return new String[0];
		}
		String[] rawArr = SPLIT_PATTERN.split(address);
		List<String> list = new ArrayList<>();
		for (String item : rawArr) {
			String trim = item.trim();
			if (StrUtil.isNotBlank(trim)) {
				list.add(trim);
			}
		}
		return list.toArray(new String[0]);
	}

	/**
	 * 判断新地址info是否比旧的匹配质量更高（层级更深）
	 * @param newInfo 新匹配
	 * @param oldInfo 上一个最优
	 * @return true=新的更好
	 */
	public static boolean isBetterAddress(AddressInfo newInfo, AddressInfo oldInfo) {
	    if (oldInfo == null || oldInfo.isEmpty()) {
	        return true;
	    }
	    // 计算当前匹配层级数量：省、市、区、街道 有值计数
	    int newDepth = countAddressDepth(newInfo);
	    int oldDepth = countAddressDepth(oldInfo);
	    return newDepth > oldDepth;
	}

	/**
	 * 统计AddressInfo填充了几级地址
	 *
	 * @param info 地址匹配结果
	 * @return 已填充的层级数量，省、市、区、街道有值即计数
	 */
	public static int countAddressDepth(AddressInfo info) {
	    int depth = 0;
	    if (StrUtil.isNotBlank(info.getProvince())) depth++;
	    if (StrUtil.isNotBlank(info.getCity())) depth++;
	    if (StrUtil.isNotBlank(info.getCounty())) depth++;
	    if (StrUtil.isNotBlank(info.getStreet())) depth++;
	    return depth;
	}

	
	
//	public static void main(String[] args) {
//		String t1 = "张三，13800138000，广东省深圳市南山区科技园南路 88 号";
//	    String t2 = "13800138000，广东省深圳市南山区科技园南路 88 号，张三";
//	    String t3 = "李四 | 13900139000 | 广州市天河区xxx";
//	    String[] arr1 = SpaUtil.split(t1);
//	    String[] arr2 = SpaUtil.split(t2);
//	    String[] arr3 = SpaUtil.split(t3);
//	    System.out.println(arr1.length); // 3
//	    System.out.println(arr2.length); // 3
//	    System.out.println(arr3.length); // 3
//	}
}
