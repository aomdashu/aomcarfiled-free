package cn.aomcarfiled.data;

/**
 * m697：桌面回前台时，组件树要不要整棵重建。
 *
 * <h4>为什么需要这条判断</h4>
 *
 * {@code HomeActivity.onResume()} 原来无条件跑 {@code applyChrome()} + {@code populate()}：
 * 前者把 body 里的 child 全摘掉再按方位重挂，后者把格子里的卡片全部 {@code new} 一遍。
 * 实测每次约 50ms（2G 车机上更久），而最常见的回桌面路径 ——「负一屏/应用页/设置 → 桌面」
 * —— 绝大多数时候什么都没改，这 50ms 纯属白花，正是用户说的「返回桌面那一下空一下」。
 *
 * <h4>为什么判据只认「从子页回来 + 布局输入没变」</h4>
 *
 * 三条失效来源各有分工：
 * <ul>
 *   <li><b>没建过</b>（{@code built=false}）—— 冷启动/重建，必须建；</li>
 *   <li><b>布局输入变了</b>（{@code layoutChanged=true}）—— 设置页里改的方位、档位、
 *       组件顺序、主题透明度全落在这个包里，{@code HomeActivity} 用一个
 *       {@code OnSharedPreferenceChangeListener} 记账，覆盖面比白名单稳；</li>
 *   <li><b>不是从子页回来</b>（{@code fromSubPage=false}）—— 从别的应用回来时应用列表、
 *       媒体会话、地图包都可能变了，保持原来「每次全量重建」的行为，不在这里省。</li>
 * </ul>
 *
 * 也就是说：只有「从自家子页回来、且这期间偏好一个键都没动」才跳过重建 —— 这条路
 * 上不可能出现新的布局输入，跳过是安全的；其余情况一律照旧重建。
 */
public final class HomeRebuildPolicy {

    private HomeRebuildPolicy() {
    }

    /**
     * @param built        组件树是否已经建过至少一次
     * @param fromSubPage  本次回前台是否由「负一屏/应用页/设置」这类子页触发
     * @param layoutChanged 上次重建之后有没有偏好键被写过
     * @return true = 需要重建
     */
    public static boolean shouldRebuild(boolean built, boolean fromSubPage, boolean layoutChanged) {
        if (!built) return true;
        if (layoutChanged) return true;
        return !fromSubPage;
    }
}
