import cn.aomcarfiled.data.NetDiskAccountPolicy;

/**
 * m522：网盘账号纯规则断言。不依赖 Android，纯 javac 直接跑。
 *
 * 锚定需求：预设收缩为蓝奏云/小飞机/光鸭 3 项且不含 123；账号表单→凭据、
 * 登录态字段（tok1/2/3）编解码往返、旧 4 字段兼容、校验、摘要不回显密码。
 */
public class NetDiskAccountPolicyCheck {
    private static int passed, failed;

    private static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + name);
        if (ok) passed++; else failed++;
    }

    public static void main(String[] args) {
        // 1. 预设集合：3 个且顺序与用户确认一致，明确没有 123
        check("预设两项且顺序正确", NetDiskAccountPolicy.PRESETS.length == 2
                && "lanzou".equals(NetDiskAccountPolicy.PRESETS[0].key)
                && "feiji".equals(NetDiskAccountPolicy.PRESETS[1].key));
        StringBuilder all = new StringBuilder();
        for (NetDiskAccountPolicy.Preset p : NetDiskAccountPolicy.PRESETS) all.append(p.name);
        check("预设不含 123 网盘", !all.toString().contains("123"));
        check("已移出的网盘不再是已知预设",
                !NetDiskAccountPolicy.isKnown("queyun")
                        && !NetDiskAccountPolicy.isKnown("shiguangwu")
                        && !NetDiskAccountPolicy.isKnown("alist"));
        check("预设名可查/未知 key 回落", "蓝奏云".equals(NetDiskAccountPolicy.nameOf("lanzou"))
                && "网盘".equals(NetDiskAccountPolicy.nameOf("nope")));
        check("只有蓝奏/小飞机已接入真实登录",
                NetDiskAccountPolicy.isImplemented("lanzou")
                        && NetDiskAccountPolicy.isImplemented("feiji")
                        && !NetDiskAccountPolicy.isImplemented("guangya"));
        check("未知 key 归一到蓝奏", "lanzou".equals(NetDiskAccountPolicy.fromForm(
                "", "123pan", "u", "p").provider)
                && !NetDiskAccountPolicy.isKnown("123pan"));

        // 2. 表单→凭据
        NetDiskAccountPolicy.Account ac = NetDiskAccountPolicy.fromForm(
                "id1", "lanzou", "  13800000000  ", "p@ss");
        check("表单字段规整（user trim、pass 原样）",
                "id1".equals(ac.id) && "lanzou".equals(ac.provider)
                        && "13800000000".equals(ac.user) && "p@ss".equals(ac.pass));

        // 3. 校验
        check("空账号被拦", NetDiskAccountPolicy.validate(NetDiskAccountPolicy.fromForm(
                "", "lanzou", "", "p")) != null);
        check("空密码被拦", NetDiskAccountPolicy.validate(NetDiskAccountPolicy.fromForm(
                "", "lanzou", "u", "")) != null);
        check("合法账号通过", NetDiskAccountPolicy.validate(ac) == null
                && NetDiskAccountPolicy.validate(null) != null);

        // 4. 登录态：tok1 有值才算已登录；光鸭未接入永远未登录
        check("未登录判定", !NetDiskAccountPolicy.isLoggedIn(ac));
        ac.tok1 = "cookie=1; ylogin=2";
        ac.tok2 = "12345";
        check("有 tok1 即已登录", NetDiskAccountPolicy.isLoggedIn(ac));
        check("未知网盘不算已登录",
                !NetDiskAccountPolicy.isLoggedIn(NetDiskAccountPolicy.fromForm(
                        "", "guangya", "u", "p")));
        check("状态行区分已登录/未登录",
                NetDiskAccountPolicy.statusLine(ac).startsWith("已登录 · ")
                        && "未登录".equals(NetDiskAccountPolicy.statusLine(
                                NetDiskAccountPolicy.fromForm("", "lanzou", "u", "p"))));

        // 5. 编解码往返（含分隔符、@ : /、中文、反斜杠、换行、token）
        java.util.ArrayList<NetDiskAccountPolicy.Account> list = new java.util.ArrayList<>();
        NetDiskAccountPolicy.Account a1 = NetDiskAccountPolicy.fromForm(
                "a", "feiji", "user@x", "p\t:a/s\\n\n中");
        a1.tok1 = "token=abc;def";
        a1.tok2 = "uuid-1234";
        a1.tok3 = "998877";
        list.add(a1);
        NetDiskAccountPolicy.Account a2 = NetDiskAccountPolicy.fromForm(
                "b", "lanzou", "13800138000", "plain");
        a2.tok1 = "ylogin=1; php=2";
        a2.tok2 = "555";
        list.add(a2);
        String enc = NetDiskAccountPolicy.encodeAccounts(list);
        java.util.List<NetDiskAccountPolicy.Account> dec = NetDiskAccountPolicy.decodeAccounts(enc);
        check("账号列表编码/解码往返一致（含登录态）", dec.size() == 2
                && "user@x".equals(dec.get(0).user)
                && "p\t:a/s\\n\n中".equals(dec.get(0).pass)
                && "feiji".equals(dec.get(0).provider)
                && "token=abc;def".equals(dec.get(0).tok1)
                && "uuid-1234".equals(dec.get(0).tok2)
                && "998877".equals(dec.get(0).tok3)
                && "ylogin=1; php=2".equals(dec.get(1).tok1)
                && "555".equals(dec.get(1).tok2));
        check("旧 4 字段记录兼容（token 为空）",
                NetDiskAccountPolicy.decodeAccounts("id\tlanzou\tu\tp").size() == 1
                        && "".equals(NetDiskAccountPolicy.decodeAccounts("id\tlanzou\tu\tp")
                        .get(0).tok1));
        check("坏数据容错：少字段跳过、空串空列表",
                NetDiskAccountPolicy.decodeAccounts("bad\n\t\t").isEmpty()
                        && NetDiskAccountPolicy.decodeAccounts(null).isEmpty()
                        && "".equals(NetDiskAccountPolicy.encodeAccounts(null)));
        StringBuilder many = new StringBuilder();
        for (int i = 0; i < 30; i++) {
            if (many.length() > 0) many.append('\n');
            many.append("id\tlanzou\tu").append(i).append("\tp");
        }
        check("账号上限 16 截断", NetDiskAccountPolicy.decodeAccounts(many.toString()).size()
                <= NetDiskAccountPolicy.MAX_ACCOUNTS);

        // 6. 摘要不回显密码
        String sum = NetDiskAccountPolicy.summary(ac);
        check("摘要含网盘名与脱敏账号、不含密码",
                sum.contains("蓝奏云") && sum.contains("138") && !sum.contains("p@ss"));

        // 6.1 m540：账号脱敏——手机号/邮箱/其它账号都不回显完整账号
        check("手机号脱敏为 138****0000",
                "138****0000".equals(NetDiskAccountPolicy.maskAccount("13800000000")));
        check("邮箱脱敏保留域名首字母",
                "a***@b.com".equals(NetDiskAccountPolicy.maskAccount("a@b.com"))
                        && "a***@b.com".equals(NetDiskAccountPolicy.maskAccount("a@b.com")));
        check("邮箱脱敏不暴露完整用户名",
                !NetDiskAccountPolicy.maskAccount("alice@example.com").contains("alice"));
        check("短账号脱敏为 1***",
                "u***".equals(NetDiskAccountPolicy.maskAccount("u"))
                        && "u***".equals(NetDiskAccountPolicy.maskAccount("u1")));
        check("非数字长账号只留首尾",
                "a***z".equals(NetDiskAccountPolicy.maskAccount("abcdefz")));
        check("空账号脱敏返回空串", "".equals(NetDiskAccountPolicy.maskAccount(""))
                && "".equals(NetDiskAccountPolicy.maskAccount(null)));
        check("摘要不暴露完整手机号", !NetDiskAccountPolicy.summary(ac).contains("13800000000"));

        // 7. m533：删除账号（按 provider 清全部同网盘记录，不影响其它网盘）
        java.util.List<NetDiskAccountPolicy.Account> delList =
                new java.util.ArrayList<>();
        NetDiskAccountPolicy.Account d1 = NetDiskAccountPolicy.fromForm("id1", "lanzou", "u1", "p1");
        d1.tok1 = "cookie";
        NetDiskAccountPolicy.Account d2 = NetDiskAccountPolicy.fromForm("id2", "feiji", "u2", "p2");
        d2.tok1 = "token";
        NetDiskAccountPolicy.Account d3 = NetDiskAccountPolicy.fromForm("id3", "lanzou", "u3", "p3");
        delList.add(d1); delList.add(d2); delList.add(d3);
        int removed = NetDiskAccountPolicy.removeProvider(delList, "lanzou");
        check("删除账号按网盘清全部记录且保留其它网盘",
                removed == 2 && delList.size() == 1
                        && "feiji".equals(delList.get(0).provider)
                        && "token".equals(delList.get(0).tok1));
        check("删除不存在的网盘返回 0、不误删",
                NetDiskAccountPolicy.removeProvider(delList, "guangya") == 0
                        && delList.size() == 1);
        check("删除后编码串不再含该网盘凭据",
                !NetDiskAccountPolicy.encodeAccounts(delList).contains("lanzou")
                        && !NetDiskAccountPolicy.encodeAccounts(delList).contains("cookie"));

        System.out.println("SUMMARY netdiskaccountpolicy " + passed + " " + failed);
        // 失败必须非 0 退出：run.sh 依赖退出码判定，否则失败会被印成全部通过
        if (failed > 0) System.exit(1);
        System.exit(failed == 0 ? 0 : 1);
    }
}
