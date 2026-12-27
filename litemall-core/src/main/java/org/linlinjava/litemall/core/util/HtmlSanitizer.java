package org.linlinjava.litemall.core.util;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.safety.Safelist;

/**
 * 富文本 HTML 白名单净化器。
 * <p>
 * 商品详情等字段由后台富文本编辑器写入、在公开 Vue 页面以 {@code v-html} 渲染，
 * 必须在服务端持久化前及对外输出前执行白名单净化，防止存储型 XSS（CWE-79）。
 * 仅放行排版与安全图片/链接标签，禁止脚本、事件属性、SVG/MathML 及危险 URL scheme。
 */
public final class HtmlSanitizer {

    private static final Safelist GOODS_DETAIL = buildGoodsDetailSafelist();

    private HtmlSanitizer() {
    }

    private static Safelist buildGoodsDetailSafelist() {
        return new Safelist()
                .addTags("p", "br", "div", "span", "h1", "h2", "h3", "h4", "h5", "h6",
                        "strong", "b", "em", "i", "u", "s", "sub", "sup",
                        "ul", "ol", "li", "blockquote", "pre", "code", "hr",
                        "table", "thead", "tbody", "tfoot", "tr", "th", "td",
                        "img", "a", "figure", "figcaption")
                .addAttributes("a", "href", "title", "target", "rel")
                .addAttributes("img", "src", "alt", "title", "width", "height")
                .addAttributes("table", "border", "cellspacing", "cellpadding")
                .addAttributes("th", "colspan", "rowspan", "align")
                .addAttributes("td", "colspan", "rowspan", "align")
                .addProtocols("a", "href", "http", "https", "mailto")
                .addProtocols("img", "src", "http", "https")
                .addEnforcedAttribute("a", "target", "_blank")
                .addEnforcedAttribute("a", "rel", "noopener noreferrer")
                .preserveRelativeLinks(false);
    }

    /**
     * 净化商品详情富文本，返回仅包含安全标签与属性的 HTML。
     */
    public static String sanitizeGoodsDetail(String dirty) {
        return sanitizeRichText(dirty);
    }

    /**
     * 净化专题正文富文本，返回仅包含安全标签与属性的 HTML。
     */
    public static String sanitizeTopicContent(String dirty) {
        return sanitizeRichText(dirty);
    }

    /**
     * 净化系统通知正文富文本，返回仅包含安全标签与属性的 HTML。
     */
    public static String sanitizeNoticeContent(String dirty) {
        return sanitizeRichText(dirty);
    }

    private static String sanitizeRichText(String dirty) {
        if (dirty == null) {
            return null;
        }
        return Jsoup.clean(normalizeProtocolRelativeImages(dirty), "", GOODS_DETAIL);
    }

    /**
     * 将协议相对图片地址（如 {@code //yanxuan.nosdn.127.net/a.jpg}）显式补全为 https，
     * 否则 jsoup 的白名单会因缺少协议而剥离 img 的 src（种子专题数据大量使用该写法）。
     * 仅改写 img[src]，链接仍必须携带 http/https/mailto 协议。
     */
    private static String normalizeProtocolRelativeImages(String dirty) {
        Document doc = Jsoup.parseBodyFragment(dirty);
        for (Element img : doc.select("img[src]")) {
            String src = img.attr("src").trim();
            if (src.startsWith("//")) {
                img.attr("src", "https:" + src);
            }
        }
        return doc.body().html();
    }
}
