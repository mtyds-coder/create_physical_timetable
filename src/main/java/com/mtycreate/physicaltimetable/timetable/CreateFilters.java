package com.mtycreate.physicaltimetable.timetable;

import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * 站点名匹配：支持 Create 时刻表里那套「纯文本 / 通配符 / 正则」的写法。
 *
 * <ul>
 *   <li>{@code 总站} —— 精确匹配（这里只做忽略大小写的精确匹配）</li>
 *   <li>{@code 东*} —— 通配符，{@code *} 匹配任意长度</li>
 *   <li>{@code /^东.+站$/} —— 斜杠包起来按正则处理</li>
 * </ul>
 */
public final class CreateFilters {

	private CreateFilters() {}

	public static boolean matches(String name, String filter) {
		if (name == null || filter == null) {
			return false;
		}
		String trimmed = filter.trim();
		if (trimmed.isEmpty()) {
			return false;
		}
		if (trimmed.length() > 2 && trimmed.startsWith("/") && trimmed.endsWith("/")) {
			try {
				return Pattern.compile(trimmed.substring(1, trimmed.length() - 1)).matcher(name)
						.find();
			} catch (PatternSyntaxException e) {
				return false;
			}
		}
		if (trimmed.indexOf('*') >= 0) {
			StringBuilder regex = new StringBuilder();
			for (String part : trimmed.split("\\*", -1)) {
				if (regex.length() > 0) {
					regex.append(".*");
				}
				regex.append(Pattern.quote(part));
			}
			try {
				return Pattern.compile(regex.toString(), Pattern.CASE_INSENSITIVE).matcher(name)
						.matches();
			} catch (PatternSyntaxException e) {
				return false;
			}
		}
		return name.trim().equalsIgnoreCase(trimmed);
	}
}
