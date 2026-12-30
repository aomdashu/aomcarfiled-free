package cn.aomcarfiled.widget;

import android.content.Context;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import cn.aomcarfiled.ui.Ticker;

/**
 * 组件基类，也是一个**容器**。
 *
 * 为什么要从 View 变成 FrameLayout：合并后的卡片是"一张卡里放几块指标"，
 * 比如时间卡 = 时钟 + 天气。这些块各自是已经实测过的小组件（空态、
 * 权限引导、告警配色都在里面），重写成一份新的自绘代码等于把那些坑再踩一遍。
 * 让卡片当容器、把现成的块摆进去，是唯一不动它们的做法。
 *
 * 变成 ViewGroup 之后有一件事必须显式打开：ViewGroup 默认 setWillNotDraw(true)，
 * 不关掉的话卡片自身（以及所有自绘小部件）的 onDraw 一次都不会被调，
 * 屏幕上只剩背景色。这个坑只在 ViewGroup 上存在，从 View 改过来时最容易漏。
 *
 * 子 View 的先后 = 绘制先后（ViewGroup 先画自己再画子 View），所以卡片可以直接
 * 在 onDraw 里画分隔线、底板，再让子块叠上去。
 */
public abstract class WidgetView extends FrameLayout implements Ticker.Listener {

    protected int w;
    protected int h;

    protected WidgetView(Context c) {
        super(c);
        setWillNotDraw(false);
        setClipToPadding(false);
        /*
         * clipChildren 保持默认 true：卡片内的指标块是并排的，"存储可用"这种
         * 标签一旦超出自己的格就会被邻居盖住。裁掉比压过去干净。
         */
    }

    /** 稳定的组件标识，用于布局持久化。 */
    public abstract String id();

    public int spanX() {
        return 1;
    }

    /** 无数据时的空态文案，基类不画，子类自己决定怎么呈现。 */
    public void refresh() {
        invalidate();
    }

    /** 卡片内部挂了子块时，子块要跟着重建（换城市、换应用这些）。 */
    public void reload() {
        invalidate();
    }

    @Override
    protected void onSizeChanged(int nw, int nh, int ow, int oh) {
        super.onSizeChanged(nw, nh, ow, oh);
        w = nw;
        h = nh;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        Ticker.add(this);
    }

    @Override
    protected void onDetachedFromWindow() {
        Ticker.remove(this);
        super.onDetachedFromWindow();
    }

    @Override
    public void onTick(long nowElapsed) {
        // 默认不重绘：只有真正需要秒级刷新的组件才覆盖它
    }

    /** 把一块子块按权重塞进竖直容器里。 */
    protected static void addWeighted(android.widget.LinearLayout parent,
                                      android.view.View child, float weight) {
        android.widget.LinearLayout.LayoutParams lp = new android.widget.LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, weight);
        parent.addView(child, lp);
    }
}
