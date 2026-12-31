package com.uziel.robot;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** The rules for links that come in messages: which site a link belongs to, and what never opens. Plain logic, no screen. */
class Links {
    // never opened, not even from a link, and never shown inside another page (a YouTube player in a news page, for example)
    static final Set<String> BAD = set(
        "youtube.com", "youtu.be", "youtube-nocookie.com", "googlevideo.com", "facebook.com", "fb.com", "fb.me", "fb.watch", "m.me", "messenger.com",
        "instagram.com", "instagr.am", "threads.net", "threads.com", "tiktok.com", "twitter.com", "x.com", "snapchat.com", "reddit.com", "redd.it",
        "pinterest.com", "pin.it", "linkedin.com", "discord.com", "discord.gg", "tumblr.com", "vk.com", "t.me", "telegram.me", "telegram.org",
        "twitch.tv", "kick.com", "vimeo.com", "dailymotion.com", "9gag.com", "likee.video", "kwai.com");
    // search engines, "open any site" services and app stores – from there one could go anywhere
    static final Set<String> GATES = set(
        "bing.com", "duckduckgo.com", "yahoo.com", "yandex.com", "yandex.ru", "baidu.com", "ecosia.org", "startpage.com", "search.brave.com", "qwant.com",
        "translate.goog", "translate.google.com", "webcache.googleusercontent.com", "images.google.com", "archive.org", "archive.ph", "archive.is", "archive.today", "12ft.io",
        "croxyproxy.com", "proxysite.com", "hide.me", "kproxy.com", "play.google.com", "apkpure.com", "apkmirror.com", "uptodown.com", "aptoide.com", "f-droid.org");
    // short links: they only pass on to the real site, so the lock waits for the real one
    static final Set<String> SHORT = set(
        "bit.ly", "bitly.com", "tinyurl.com", "did.li", "goo.gl", "t.co", "cutt.ly", "rb.gy", "ow.ly", "is.gd", "v.gd", "s.id", "shorturl.at", "page.link", "app.link",
        "onelink.me", "forms.gle", "lnkd.in", "share.google", "search.app", "g.co", "amzn.to", "wp.me", "trib.al", "dlvr.it", "mailchi.mp", "urlz.fr", "t.ly", "short.gy", "tiny.cc", "rebrand.ly", "smarturl.it", "l.ead.me", "sms.to", "go2l.ink", "buff.ly");
    // card payment pages that sites (also government ones) send you to and back
    static final Set<String> PAY = set(
        "tranzila.com", "creditguard.co.il", "cardcom.solutions", "cardcom.co.il", "payplus.co.il", "meshulam.co.il", "pelecard.biz", "z-credit.com",
        "hyp.co.il", "yaad.net", "yaadpay.co.il", "paypal.com", "isracard.co.il", "cal-online.co.il", "max.co.il", "bitpay.co.il", "cardinalcommerce.com");
    // endings where the site's name is one part further to the left
    static final Set<String> SECOND = set("co", "org", "ac", "net", "muni", "k12", "gov", "com", "edu");
    // places where every user has a site of his own: each full name is a separate site
    static final Set<String> SHARED = set("google.com", "github.io", "blogspot.com", "wixsite.com", "netlify.app", "vercel.app", "web.app", "pages.dev", "workers.dev",
        "herokuapp.com", "sharepoint.com", "wordpress.com", "weebly.com", "firebaseapp.com", "amazonaws.com", "cloudfront.net", "azurewebsites.net", "windows.net", "googleusercontent.com");
    private static final Pattern LATIN = Pattern.compile("(^|[^a-z])(porn|xxx|sex(?!ual|=|olog)|nude|naked|nsfw|hentai|onlyfans|erotic|erotik|escort|xvideo|xhamster|xnxx|pornhub|redtube|youporn|boobs|milf|fetish|camgirl|stripper|striptease|playboy|lingerie|bikini|topless|hookup|tinder|chaturbate|casino|croxyproxy|proxysite|unblock)");
    private static final String[] HEB = {"סקס", "פורנו", "עירום", "ארוטי", "אירוטי", "נערות ליווי", "חשפנ", "ביקיני", "הלבשה תחתונה", "קזינו", "הימורים"};
    private static final Pattern GOOGLE = Pattern.compile("(www\\.|m\\.)?google\\.[a-z]{2,3}(\\.[a-z]{2})?");

    private static Set<String> set(String... a) { return new HashSet<>(Arrays.asList(a)); }

    static String clean(String h) { h = h == null ? "" : h.toLowerCase(Locale.ROOT); while (h.endsWith(".")) h = h.substring(0, h.length() - 1); return h; }

    /** is the host this name, or something.this-name */
    static boolean in(Set<String> s, String host) {
        String h = clean(host);
        while (true) { if (s.contains(h)) return true; int d = h.indexOf('.'); if (d < 0) return false; h = h.substring(d + 1); }
    }
    static boolean gov(String host) { String h = clean(host); return h.equals("gov.il") || h.endsWith(".gov.il"); }
    static boolean isIp(String host) { String h = clean(host); return h.isEmpty() || h.indexOf('.') < 0 || h.indexOf(':') >= 0 || h.matches("[0-9.]+") || h.matches("(.*\\.)?0x[0-9a-f]+"); }

    /** the site a host belongs to. All the government sites are one site: they send you to each other (login, payment). */
    static String site(String host) {
        String h = clean(host);
        if (h.startsWith("www.")) h = h.substring(4);
        if (gov(h)) return "gov.il";
        if (in(SHARED, h)) return h;
        String[] p = h.split("\\.");
        int n = p.length >= 3 && p[p.length - 1].length() == 2 && SECOND.contains(p[p.length - 2]) ? 3 : 2;
        if (p.length <= n) return h;
        StringBuilder b = new StringBuilder();
        for (int i = p.length - n; i < p.length; i++) b.append(i > p.length - n ? "." : "").append(p[i]);
        return b.toString();
    }

    /** never opens, whoever sent it */
    static boolean bad(String host, String path, String decodedUrl) {
        String h = clean(host), p = path == null ? "" : path;
        if (gov(h)) return false;
        if (isIp(h) || in(BAD, h) || in(GATES, h)) return true;
        if (GOOGLE.matcher(h).matches() && search(p)) return true;   // the search pages; the rest of google.com (share links, forms, calendar...) is fine
        if (h.endsWith("whatsapp.com") && p.startsWith("/channel")) return true;
        String u = decodedUrl == null ? h : decodedUrl.toLowerCase(Locale.ROOT);
        if (LATIN.matcher(u).find()) return true;
        for (String w : HEB) if (u.contains(w)) return true;
        return false;
    }

    private static boolean search(String p) {
        if (p.isEmpty() || p.equals("/")) return true;
        for (String s : new String[]{"/search", "/webhp", "/imghp", "/images", "/imgres", "/videohp", "/nwshp", "/ai", "/custom", "/cse", "/preferences", "/advanced", "/m", "/xhtml", "/lens"}) if (p.equals(s) || p.startsWith(s + "/") || p.startsWith(s + "?")) return true;
        return false;
    }

    /** the real address inside a wrapping one: google.com/url?q=, l.facebook.com/l.php?u=, google.com/amp/s/... */
    static String inner(String host, String path, java.util.function.Function<String, String> query) {
        String h = clean(host), p = path == null ? "" : path, t = null;
        if (GOOGLE.matcher(h).matches()) {
            if (p.equals("/url")) { t = query.apply("q"); if (t == null) t = query.apply("url"); }
            else if (p.startsWith("/amp/s/")) t = "https://" + p.substring(7);
            else if (p.startsWith("/amp/")) t = "http://" + p.substring(5);
        } else if ((h.equals("l.facebook.com") || h.equals("lm.facebook.com") || h.equals("l.instagram.com") || h.equals("l.messenger.com") || h.equals("l.wl.co")) && query != null) t = query.apply("u");
        else if (h.endsWith("linkedin.com") && (p.startsWith("/redir") || p.startsWith("/safety/go"))) t = query.apply("url");
        else if (h.endsWith("youtube.com") && p.equals("/redirect")) t = query.apply("q");
        return t != null && t.startsWith("http") ? t : null;
    }

    /** may this page open inside a window that is locked to one site */
    static boolean allowed(String locked, String host) { return locked == null || site(host).equals(locked) || in(PAY, host); }
}
