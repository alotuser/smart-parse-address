package com.alotuser.address;

import com.alotuser.address.assets.UserInfo;
import com.alotuser.address.data.UrlAddressDataLoader;
import com.alotuser.address.util.JsonUtil;

import cn.alotus.core.date.TimeInterval;
import cn.alotus.core.lang.Console;


class SmartParseTest {

	
	public static TimeInterval timer = new TimeInterval();
	
	public static void main(String[] args) {

		// 本地指定文件：相对路径、Windows 绝对路径都支持（内部转成 file: URL，空格和中文会自动编码）
		// 远程数据源直接写 http/https 地址；不设置则默认读 classpath 下的 areaData.json
		String url = "file:D:\\tg\\areaData.json";
		SmartAgent.setGlobalAddressDataLoader(new UrlAddressDataLoader(url));

		
 
		timer.start("A1");
		String textA1 = "收货人: 李丽 手机号码: 13166666666 所在地区: 上海市黄浦区 详细地址: 南苏州路333号中国东方航空公司\n";
		UserInfo userInfoA1 = SmartAgent.parseUserAddressString(textA1).getUserInfo();
		System.out.println(JsonUtil.toJsonStr(userInfoA1));
		Console.log("Timer A1 took {} ms", timer.intervalMs("A1"));
		
		timer.start("A2");
		String textA2 = "收货人: 李丽 手机号码: 13166666666 地址: 上海市黄浦区 详细地址: 南苏州路333号中国东方航空公司";
		UserInfo userInfoA2 = SmartAgent.parseUserAddressString(textA2).getUserInfo();
		System.out.println(JsonUtil.toJsonStr(userInfoA2));
		Console.log("Timer A2 took {} ms", timer.intervalMs("A2"));
		
		timer.start("A3");
		String textA3 = "姓名: 李丽 电话: 13166666666 地址: 上海市黄浦区 详细地址: 南苏州路333号中国东方航空公司";
		UserInfo userInfoA3 = SmartAgent.parseUserAddressString(textA3).getUserInfo();
		System.out.println(JsonUtil.toJsonStr(userInfoA3));
		Console.log("Timer A3 took {} ms", timer.intervalMs("A3"));
		
		timer.start("B1");
		String textB1 = "李丽13166666666上海市黄浦区南苏州路333号中国东方航空公司";
		UserInfo userInfoB1 = SmartAgent.parseUserAddressString(textB1).getUserInfo();
		System.out.println(JsonUtil.toJsonStr(userInfoB1));
		Console.log("Timer B1 took {} ms", timer.intervalMs("B1"));
		
		timer.start("B2");
		String textB2 = "上海市黄浦区南苏州路333号中国东方航空公司13166666666李丽";
		UserInfo userInfoB2 = SmartAgent.parseUserAddressString(textB2).getUserInfo();
		System.out.println(JsonUtil.toJsonStr(userInfoB2));
		Console.log("Timer B2 took {} ms", timer.intervalMs("B2"));
		
		timer.start("C1");
		String textC1 = "上海市黄浦区南苏州路333号中国东方航空公司";
		UserInfo userInfoC1 = SmartAgent.parseUserAddressString(textC1).getUserInfo();
		System.out.println(JsonUtil.toJsonStr(userInfoC1));
		Console.log("Timer C1 took {} ms", timer.intervalMs("C1"));
		
		timer.start("C2");
		String textC2 = "大东庄村 2005 号 张三18888888888";
		UserInfo userInfoC2 = SmartAgent.parseUserAddressString(textC2).getUserInfo();
		System.out.println(JsonUtil.toJsonStr(userInfoC2));
		Console.log("Timer C2 took {} ms", timer.intervalMs("C2"));
		
		timer.start("C3");
		String textC3 = "赵大哥 重庆市.重庆市.巴南区.一品街道重庆市，巴南区，一品镇 18000000000";//赵大哥 重庆市重庆市巴南区一品街道重庆市，巴南区，一品镇 18000000000
		UserInfo userInfoC3 = SmartAgent.parseUserAddressString(textC3).getUserInfo();
		System.out.println(JsonUtil.toJsonStr(userInfoC3));
		Console.log("Timer C3 took {} ms", timer.intervalMs("C3"));
		

	}

}
