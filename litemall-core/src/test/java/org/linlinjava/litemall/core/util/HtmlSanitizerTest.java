package org.linlinjava.litemall.core.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 商品详情富文本白名单净化回归测试（Gitee #IK5SVR，CWE-79 存储型 XSS）。
 */
public class HtmlSanitizerTest {

    @Test
    public void testNullInput() {
        assertNull(HtmlSanitizer.sanitizeGoodsDetail(null));
    }

    @Test
    public void testStripScriptsAndEventHandlers() {
        String dirty = "<div onclick=\"alert(1)\">正常文字<script>alert('xss')</script>"
                + "<img src=\"https://example.com/a.jpg\" onerror=\"alert(2)\"></div>";
        String clean = HtmlSanitizer.sanitizeGoodsDetail(dirty);
        assertFalse(clean.contains("script"));
        assertFalse(clean.contains("onclick"));
        assertFalse(clean.contains("onerror"));
        assertFalse(clean.contains("alert"));
        assertTrue(clean.contains("正常文字"));
        assertTrue(clean.contains("https://example.com/a.jpg"));
    }

    @Test
    public void testStripDangerousProtocols() {
        String dirty = "<a href=\"javascript:alert(1)\">点我</a>"
                + "<a href=\"https://example.com\">安全链接</a>"
                + "<img src=\"data:text/html;base64,PHNjcmlwdD4=\">";
        String clean = HtmlSanitizer.sanitizeGoodsDetail(dirty);
        assertFalse(clean.contains("javascript:"));
        assertFalse(clean.contains("data:"));
        assertTrue(clean.contains("href=\"https://example.com\""));
        assertTrue(clean.contains("rel=\"noopener noreferrer\""));
        assertTrue(clean.contains("target=\"_blank\""));
    }

    @Test
    public void testStripSvgAndMathML() {
        String dirty = "<svg onload=\"alert(1)\"><script>alert(2)</script></svg>"
                + "<math><mtext></mtext></math><p>商品描述</p>";
        String clean = HtmlSanitizer.sanitizeGoodsDetail(dirty);
        assertFalse(clean.contains("<svg"));
        assertFalse(clean.contains("<math"));
        assertFalse(clean.contains("onload"));
        assertTrue(clean.contains("<p>商品描述</p>"));
    }

    @Test
    public void testPreserveSafeFormatting() {
        String dirty = "<h3>规格</h3><p style=\"color:red\">描述<b>加粗</b></p>"
                + "<ul><li>第一项</li></ul><table><tr><td>1</td></tr></table>"
                + "<img src=\"http://yanxuan.nosdn.127.net/a.jpg\" alt=\"商品图\"/>";
        String clean = HtmlSanitizer.sanitizeGoodsDetail(dirty);
        assertTrue(clean.contains("<h3>规格</h3>"));
        assertTrue(clean.contains("<b>加粗</b>"));
        assertTrue(clean.contains("<li>第一项</li>"));
        assertTrue(clean.contains("<td>1</td>"));
        assertTrue(clean.contains("alt=\"商品图\""));
        assertFalse(clean.contains("style="));
    }

    @Test
    public void testIdempotent() {
        String dirty = "<p onclick=\"x()\">详情<script>y()</script></p>";
        assertEquals(HtmlSanitizer.sanitizeGoodsDetail(dirty),
                HtmlSanitizer.sanitizeGoodsDetail(HtmlSanitizer.sanitizeGoodsDetail(dirty)));
    }

    @Test
    public void testTopicContentStripsDangerousTagsAttributesAndProtocols() {
        String dirty = "<h2>专题标题</h2><p onmouseover=\"alert(1)\">专题正文"
                + "<script>alert('xss')</script><iframe src=\"https://evil.example\"></iframe>"
                + "<img src=\"x\" onerror=\"alert(2)\">"
                + "<a href=\"javascript:alert(3)\">危险链接</a>"
                + "<a href=\"https://example.com\">安全链接</a></p>";
        String clean = HtmlSanitizer.sanitizeTopicContent(dirty);
        assertTrue(clean.contains("<h2>专题标题</h2>"));
        assertTrue(clean.contains("专题正文"));
        assertTrue(clean.contains("href=\"https://example.com\""));
        assertFalse(clean.contains("<script"));
        assertFalse(clean.contains("<iframe"));
        assertFalse(clean.contains("onmouseover"));
        assertFalse(clean.contains("onerror"));
        assertFalse(clean.contains("javascript:"));
        assertFalse(clean.contains("alert"));
    }

    @Test
    public void testTopicContentOnlyUnsafeTagsBecomesEmpty() {
        assertEquals("", HtmlSanitizer.sanitizeTopicContent("<script>alert(1)</script><svg onload=\"alert(2)\"/>"));
    }

    @Test
    public void testPreserveProtocolRelativeImageUrls() {
        String dirty = "<p>专题图片</p>"
                + "<img src=\"//yanxuan.nosdn.127.net/75c55a13fde5eb2bc2dd6813b4.jpg\" onerror=\"alert(1)\">"
                + "<img src=\"https://yanxuan.nosdn.127.net/other.jpg\">"
                + "<a href=\"//evil.example\">相对协议链接</a>";
        String clean = HtmlSanitizer.sanitizeTopicContent(dirty);
        assertTrue(clean.contains("src=\"https://yanxuan.nosdn.127.net/75c55a13fde5eb2bc2dd6813b4.jpg\""));
        assertTrue(clean.contains("src=\"https://yanxuan.nosdn.127.net/other.jpg\""));
        assertFalse(clean.contains("href=\"//evil.example\""));
        assertFalse(clean.contains("onerror"));
        assertFalse(clean.contains("alert(1)"));
        assertEquals(clean, HtmlSanitizer.sanitizeTopicContent(clean));
    }

    @Test
    public void testGoodsDetailPreservesProtocolRelativeImages() {
        String clean = HtmlSanitizer.sanitizeGoodsDetail("<img src=\"//yanxuan.nosdn.127.net/goods.jpg\">");
        assertTrue(clean.contains("src=\"https://yanxuan.nosdn.127.net/goods.jpg\""));
    }
}
