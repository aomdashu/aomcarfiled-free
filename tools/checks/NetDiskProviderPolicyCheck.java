import cn.aomcarfiled.data.NetDiskFilePolicy;
import cn.aomcarfiled.data.NetDiskProviderPolicy;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

/**
 * m522：蓝奏云 / 小飞机账号接口纯规则断言。不依赖 Android，纯 javac 直接跑。
 *
 * 锚定需求：未登录三级显示登录、已登录列文件。这里钉住登录/列表/直链的请求体、
 * 响应字段解析、小飞机 AES 签名（与反编译 of/c.n 一致）、JSON 解析容错。
 */
public class NetDiskProviderPolicyCheck {
    private static int passed, failed;

    private static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + name);
        if (ok) passed++; else failed++;
    }

    /** 读源码做结构断言（检查运行目录是工程根，见 run.sh）。 */
    private static String src(String rel) {
        try {
            Path p = Paths.get(rel);
            return new String(Files.readAllBytes(p), StandardCharsets.UTF_8);
        } catch (Throwable t) {
            return "";
        }
    }

    public static void main(String[] args) {
        // 1. 蓝奏登录
        String body = NetDiskProviderPolicy.lanzouLoginBody("138 0013", "p&w=1");
        check("蓝奏登录体含 task=3 且 URL 编码",
                body.startsWith("task=3&uid=138+0013&pwd=p%26w%3D1")
                        && body.contains("setSessionId="));
        check("蓝奏登录成功取 info.id", "123456".equals(
                NetDiskProviderPolicy.lanzouLoginUid("{\"zt\":1,\"info\":{\"id\":123456,\"name\":\"x\"}}")));
        check("蓝奏登录失败返回空 uid 并给原因",
                "".equals(NetDiskProviderPolicy.lanzouLoginUid("{\"zt\":0,\"info\":\"密码错误\"}"))
                        && "密码错误".equals(NetDiskProviderPolicy.lanzouLoginError(
                        "{\"zt\":0,\"info\":\"密码错误\"}")));
        check("蓝奏登录非 JSON 容错", "登录出错".equals(
                NetDiskProviderPolicy.lanzouLoginError("<html>bad</html>")));

        // 2. 蓝奏列表
        String dirJson = "{\"zt\":1,\"text\":[{\"name\":\"docs\",\"fol_id\":\"111\",\"folder_des\":\"\"},"
                + "{\"name\":\"空\",\"fol_id\":\"\",\"folder_des\":\"\"}]}";
        List<NetDiskProviderPolicy.Entry> dirs = NetDiskProviderPolicy.parseLanzouFolders(dirJson);
        check("蓝奏目录解析取 name/fol_id、跳过空 id",
                dirs.size() == 1 && dirs.get(0).dir && "docs".equals(dirs.get(0).name)
                        && "111".equals(dirs.get(0).path));
        String fileJson = "{\"zt\":1,\"text\":[{\"name_all\":\"a.apk\",\"id\":\"222\",\"size\":\"1.5 M\"},"
                + "{\"name_all\":\"b.txt\",\"id\":\"333\",\"size\":\"12\"}]}";
        List<NetDiskProviderPolicy.Entry> files = NetDiskProviderPolicy.parseLanzouFiles(fileJson);
        check("蓝奏文件解析取 name_all/id/size",
                files.size() == 2 && !files.get(0).dir && "a.apk".equals(files.get(0).name)
                        && "222".equals(files.get(0).path)
                        && files.get(0).size == 0 && files.get(1).size == 12);
        check("蓝奏列表失败返回空",
                NetDiskProviderPolicy.parseLanzouFolders("{\"zt\":0}").isEmpty()
                        && NetDiskProviderPolicy.parseLanzouFiles("oops").isEmpty());

        // 3. 蓝奏直链（task=22）
        check("蓝奏直链拼 is_newd + / + f_id", "https://cdn.x/abc".equals(
                NetDiskProviderPolicy.lanzouDirectUrl(
                        "{\"zt\":1,\"info\":{\"is_newd\":\"https://cdn.x\",\"f_id\":\"abc\"}}")));
        check("蓝奏直链失败返回空", "".equals(
                NetDiskProviderPolicy.lanzouDirectUrl("{\"zt\":0,\"info\":\"x\"}")));

        // 4. 小飞机登录/用户信息/列表
        String fb = NetDiskProviderPolicy.feijiLoginBody("u\"1", "p\\2");
        check("小飞机登录体 JSON 转义", fb.contains("\"loginName\":\"u\\\"1\"")
                && fb.contains("\"loginPwd\":\"p\\\\2\""));
        check("小飞机登录成功取 appToken（顶层与 data）",
                "tk1".equals(NetDiskProviderPolicy.feijiLoginToken("{\"code\":200,\"appToken\":\"tk1\"}"))
                        && "tk2".equals(NetDiskProviderPolicy.feijiLoginToken(
                        "{\"code\":200,\"data\":{\"appToken\":\"tk2\"}}")));
        check("小飞机登录失败取 msg",
                "".equals(NetDiskProviderPolicy.feijiLoginToken("{\"code\":400,\"msg\":\"密码错误\"}"))
                        && "密码错误".equals(NetDiskProviderPolicy.feijiError(
                        "{\"code\":400,\"msg\":\"密码错误\"}")));
        check("小飞机 userId 取 map.userId", "99".equals(
                NetDiskProviderPolicy.feijiUserId("{\"code\":200,\"map\":{\"userId\":99}}")));
        // m529 纠错：反编译 ba/b.java case9（feejii.com 真实规则）是 fileType==2 判目录、
        // 目录读 folderName/folderId、文件读 fileName/fileId/fileSize。m527 误把 case0
        // （光鸭 guangyapan.com 的 containsKey("fileSize")）当成小飞机规则，这里按新语义重写。
        String feijiList = "{\"code\":200,\"list\":["
                + "{\"fileType\":2,\"folderName\":\"docs\",\"folderId\":\"f1\",\"updTime\":\"t\"},"
                + "{\"fileType\":0,\"fileName\":\"a.apk\",\"fileId\":\"x2\",\"fileSize\":4096,\"updTime\":\"t\"}],"
                + "\"totalPage\":1,\"offset\":0}";
        List<NetDiskProviderPolicy.Entry> fe = NetDiskProviderPolicy.parseFeijiList(feijiList);
        check("小飞机列表按 fileType==2 判目录、各读对应字段",
                fe.size() == 2 && fe.get(0).dir && "docs".equals(fe.get(0).name)
                        && "f1".equals(fe.get(0).path)
                        && !fe.get(1).dir && "a.apk".equals(fe.get(1).name)
                        && "x2".equals(fe.get(1).path) && fe.get(1).size == 4096);
        // 数字 fileType/fileId/fileSize（真实 JSON 常给数字）必须照样解析
        List<NetDiskProviderPolicy.Entry> fnum = NetDiskProviderPolicy.parseFeijiList(
                "{\"code\":200,\"list\":[{\"fileType\":0,\"fileName\":\"n.apk\",\"fileId\":12345,\"fileSize\":2048}]}");
        check("小飞机数字 fileType/fileId/fileSize 解析",
                fnum.size() == 1 && !fnum.get(0).dir && "12345".equals(fnum.get(0).path)
                        && fnum.get(0).size == 2048);
        // 服务端偶发目录项漏 folderName/folderId 只给 fileName/fileId：兜底不能整条丢
        List<NetDiskProviderPolicy.Entry> ffall = NetDiskProviderPolicy.parseFeijiList(
                "{\"code\":200,\"list\":[{\"fileType\":2,\"fileName\":\"docs\",\"fileId\":\"f9\"}]}");
        check("小飞机目录项 fileName/fileId 兜底",
                ffall.size() == 1 && ffall.get(0).dir && "docs".equals(ffall.get(0).name)
                        && "f9".equals(ffall.get(0).path));
        check("小飞机列表失败返回空", NetDiskProviderPolicy.parseFeijiList(
                "{\"code\":400,\"msg\":\"token is expired\"}").isEmpty());
        check("小飞机分页判断 totalPage>offset",
                NetDiskProviderPolicy.feijiHasMore("{\"totalPage\":3,\"offset\":0}")
                        && !NetDiskProviderPolicy.feijiHasMore("{\"totalPage\":1,\"offset\":1}"));
        // m524：空目录响应 code=200、msg="成功"、list=[] 是合法结果，不能当错误抛
        check("小飞机空目录不是错误",
                NetDiskProviderPolicy.feijiListError(
                        "{\"msg\":\"成功\",\"total\":0,\"code\":200,\"offset\":1,\"totalPage\":0,\"limit\":110,\"list\":[]}") == null
                        && "用户账号不存在".equals(NetDiskProviderPolicy.feijiListError(
                        "{\"msg\":\"用户账号不存在\",\"code\":-1}"))
                        && "登录失效，请重新登录".equals(NetDiskProviderPolicy.feijiListError(
                        "{\"msg\":\"token is expired\",\"code\":-1}")));

        // 5. 小飞机签名（AES/ECB/PKCS5，与反编译 of/c.n 同算法，用固定样本核对）
        String sig = NetDiskProviderPolicy.feijiSign(1234567890L);
        check("小飞机签名固定样本一致", "7BAC18DEC4700E2C170EF741E7AAA81A".equals(sig));
        check("签名非空且每次一致", sig.length() == 32 && sig.equals(
                NetDiskProviderPolicy.feijiSign(1234567890L)));

        // 6. JSON 解析容错
        check("JSON 解析容错", NetDiskProviderPolicy.parse(null) == null
                && NetDiskProviderPolicy.parse("not json") == null
                && NetDiskProviderPolicy.parse("{\"a\":1}") != null);

        // 7. m534：蓝奏下载完整链路（根因：task=22 返回的是分享落地页 HTML，不是文件）
        check("acw_sc__v2 解算与应用管家 a9/o.F 一致（固定样本）",
                "codelen=1; pc_ad1=1; acw_sc__v2=6b226c94c55e98c8b25dca31eb8f88cf5f22a146".equals(
                        NetDiskProviderPolicy.lanzouAcwCookie(
                                "FEAF84C25C834D5B7BD6BCE2BC8221B87AB324CF")));
        check("acw 参数从挑战页 HTML 取 arg1",
                "FEAF84C25C834D5B7BD6BCE2BC8221B87AB324CF".equals(
                        NetDiskProviderPolicy.lanzouAcwArg1(
                                "<html><script>var arg1='FEAF84C25C834D5B7BD6BCE2BC8221B87AB324CF';...</script>")));
        check("acw 空/短参数返回空串（不越界）",
                "".equals(NetDiskProviderPolicy.lanzouAcwCookie(null))
                        && "".equals(NetDiskProviderPolicy.lanzouAcwCookie("ABC")));

        // 分享密码页：isngis 先声明空串再赋真值，必须取最后一次赋值
        String pwdHtml = "<script>var isngis = '';\nvar isngis = 'SIGN123';\n"
                + "var kdns = 1;\n$.ajax({ type:'post', url:'https://apifile2.woozooo.com/ajaxfile.php?file=1',"
                + " data : { 'action':'downprocess','sign':isngis,'kd':kdns,'p':pwd } });</script>"
                + "<input id=\"pwd\" value=\"\" />";
        check("分享页识别密码页并取 isngis（取最后一次赋值）",
                NetDiskProviderPolicy.lanzouShareNeedsPwd(pwdHtml)
                        && "SIGN123".equals(NetDiskProviderPolicy.lanzouPwdSign(pwdHtml)));
        check("密码页取 ajaxfile 地址与 kd",
                "https://apifile2.woozooo.com/ajaxfile.php?file=1".equals(
                        NetDiskProviderPolicy.lanzouPwdAjaxUrl(pwdHtml))
                        && "1".equals(NetDiskProviderPolicy.lanzouPwdKd(pwdHtml)));
        check("密码页响应取 dom/file/url 与错误",
                "https://d.x/file/?abc".equals(NetDiskProviderPolicy.lanzouPwdFinalUrl(
                        "{\"zt\":1,\"dom\":\"https://d.x\",\"url\":\"?abc\"}"))
                        && "文件无法识别".equals(NetDiskProviderPolicy.lanzouPwdError(
                        "{\"zt\":0,\"inf\":\"文件无法识别\"}"))
                        && "".equals(NetDiskProviderPolicy.lanzouPwdFinalUrl("{\"zt\":0}")));

        // 无密码页：<iframe src> + ajaxfiles 的 var 变量
        String noPwdHtml = "<div class=\"d2\"><iframe class=\"ifr2\" src=\"/fn?X1\" frameborder=\"0\">"
                + "</iframe></div>";
        check("无密码页取 iframe src 且不误判密码页",
                "/fn?X1".equals(NetDiskProviderPolicy.lanzouIframeSrc(noPwdHtml))
                        && !NetDiskProviderPolicy.lanzouShareNeedsPwd(noPwdHtml));
        String ifrHtml = "<script>var ajaxdata = 'ZdtQ'; var wp_sign = 'WP1';\n"
                + "$.ajax({ type:'post', url:'/ajaxfiles.php?file=255552067',"
                + " data : { 'action':'downprocess','websignkey':ajaxdata,'signs':ajaxdata,"
                + "'sign':wp_sign,'websign':'','kd':kdns,'ves':1 } });</script>";
        check("iframe 页取 ajaxfiles 地址与变量",
                "/ajaxfiles.php?file=255552067".equals(
                        NetDiskProviderPolicy.lanzouIframeAjaxUrl(ifrHtml))
                        && "ZdtQ".equals(NetDiskProviderPolicy.lanzouIframeVar(ifrHtml, "ajaxdata"))
                        && "WP1".equals(NetDiskProviderPolicy.lanzouIframeVar(ifrHtml, "wp_sign")));
        check("iframe 下载响应取 dom/file/url",
                "https://developer4.lanrar.com/file/?U".equals(
                        NetDiskProviderPolicy.lanzouIframeFinalUrl(
                                "{\"zt\":1,\"dom\":\"https://developer4.lanrar.com\",\"url\":\"?U\"}"))
                        && "".equals(NetDiskProviderPolicy.lanzouIframeFinalUrl(
                        "{\"zt\":0,\"inf\":\"文件无法识别\"}")));

        // m537：小飞机列表接口按 Accept-Encoding 分流——缺这个头时同一 token 同一秒
        // 只返回 total=0 / list=[]（实测：无头 0 条，带 gzip 12 条）。钉住请求头必须声明 gzip。
        String clientSrc = src("app/src/main/java/cn/aomcarfiled/data/NetDiskProviderClient.java");
        check("HTTP 请求头固定声明 Accept-Encoding: gzip（小飞机列表缺它返回空）",
                clientSrc.contains("Accept-Encoding: gzip\\r\\n"));
        check("响应体按 Content-Encoding: gzip 解压（与声明配套）",
                clientSrc.contains("GZIPInputStream"));

        // m567：小飞机 fileIcon 是现成缩略图（应用管家 x9/y5.java i13==20 直接下载它），
        // 解析要落到 Entry.thumb；只保留 http(s) 绝对地址，assets/... 占位图标路径不算。
        String iconJson = "{\"code\":200,\"list\":[{\"fileType\":1,\"fileName\":\"p.jpg\",\"fileId\":\"A\","
                + "\"fileSize\":1,\"fileIcon\":\"https://dl-v.feijix.com/x.jpg\"},"
                + "{\"fileType\":1,\"fileName\":\"q.mp4\",\"fileId\":\"B\",\"fileSize\":2,"
                + "\"fileIcon\":\"https://dl-v.feijix.com/y.gz\"},"
                + "{\"fileType\":1,\"fileName\":\"r.zip\",\"fileId\":\"C\",\"fileSize\":3,"
                + "\"fileIcon\":\"assets/images/tab_file/icon/zip.png\"},"
                + "{\"fileType\":1,\"fileName\":\"s.zip\",\"fileId\":\"D\",\"fileSize\":4}]}";
        List<NetDiskProviderPolicy.Entry> icons = NetDiskProviderPolicy.parseFeijiList(iconJson);
        check("m567 小飞机 fileIcon 解析为缩略图地址（assets 相对路径忽略）",
                icons.size() == 4
                        && "https://dl-v.feijix.com/x.jpg".equals(icons.get(0).thumb)
                        && "https://dl-v.feijix.com/y.gz".equals(icons.get(1).thumb)
                        && "".equals(icons.get(2).thumb)
                        && "".equals(icons.get(3).thumb));

        // m567：缩略图缓存头校验——历史缓存里有蓝奏分享页 HTML 和 mp4 文件前缀，
        // 旧实现只判存在就复用，缩略图永远不重拉。头字节必须是图片魔数才认。
        check("m567 缩略图缓存头校验：图片魔数通过、HTML/视频头/过短拒绝",
                NetDiskFilePolicy.validThumbBytes(new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0}, 4)
                        && NetDiskFilePolicy.validThumbBytes(
                        new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47}, 4)
                        && NetDiskFilePolicy.validThumbBytes(
                        new byte[]{'G', 'I', 'F', '8', '9', 'a'}, 6)
                        && !NetDiskFilePolicy.validThumbBytes(
                        new byte[]{'<', '!', 'D', 'O', 'C', 'T', 'Y', 'P', 'E'}, 9)
                        && !NetDiskFilePolicy.validThumbBytes(
                        new byte[]{0, 0, 0, 0x20, 'f', 't', 'y', 'p'}, 8)
                        && !NetDiskFilePolicy.validThumbBytes(new byte[]{(byte) 0xFF, (byte) 0xD8}, 2)
                        && !NetDiskFilePolicy.validThumbBytes(null, 0));

        System.out.println("SUMMARY netdiskproviderpolicy " + passed + " " + failed);
        // 失败必须非 0 退出：run.sh 依赖退出码判定，否则失败会被印成全部通过
        if (failed > 0) System.exit(1);
        System.exit(failed == 0 ? 0 : 1);
    }
}
