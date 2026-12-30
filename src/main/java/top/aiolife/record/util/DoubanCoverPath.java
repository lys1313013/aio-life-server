package top.aiolife.record.util;

import java.util.regex.Pattern;

/** 来源下载与榜单查询使用相同的路径规则。第一组是图片规格，第二组是图片标识。 */
public record DoubanCoverPath(String variant, String externalKey) {
    public static final String PHOTO = "^/view/photo/([^/]+)/(?:public/)?(p[0-9]+)[.][A-Za-z0-9]+$";
    public static final String BOOK = "^/view/subject/([^/]+)/public/(s[0-9]+)[.][A-Za-z0-9]+$";
    private static final Pattern PHOTO_PATTERN = Pattern.compile(PHOTO);
    private static final Pattern BOOK_PATTERN = Pattern.compile(BOOK);

    public static DoubanCoverPath parse(String path, boolean book) {
        var pattern = book && path.startsWith("/view/subject/") ? BOOK_PATTERN : PHOTO_PATTERN;
        var match = pattern.matcher(path);
        if (!match.matches()) {
            throw new IllegalArgumentException("不支持的豆瓣封面路径");
        }
        return new DoubanCoverPath(match.group(1), match.group(2));
    }
}
