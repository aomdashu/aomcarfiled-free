import cn.aomcarfiled.data.SceneClockPolicy;

/**
 * m668：动画壁纸可暂停逻辑时钟断言。
 * 核心：换页停帧期间时钟冻结，恢复后接续，列车取模不会回绕倒退。
 */
public final class SceneClockCheck {
    private static int pass, fail;

    private static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + name);
        if (ok) pass++; else fail++;
    }

    /** 列车位置：life = 逻辑时间 % 周期；> travel 段为空档。 */
    private static final long PERIOD = 30000L, TRAVEL = 24000L;
    private static float trainX(long now, int w) {
        long life = now % PERIOD;
        if (life > TRAVEL) return -1f;             // 空档
        float p = life / (float) TRAVEL;
        return p * w;                              // 只关心单调性
    }

    public static void main(String[] args) {
        // 1. 不暂停时逻辑时间 = 绝对时间
        SceneClockPolicy c = new SceneClockPolicy();
        check("未暂停时 now=绝对时间", c.now(1000L) == 1000L);

        // 2. 暂停期间时钟冻结（绝对时间走，逻辑时间不动）
        c.pause(1000L);
        check("暂停起点冻结", c.now(1000L) == 1000L && c.now(3000L) == 1000L && c.now(9000L) == 1000L);

        // 3. 恢复后接续：绝对时间 +8000，但 closed 累加 8000，逻辑时间只前进 0
        c.resume(9000L);
        check("恢复后 closed 累加暂停时长", c.closedMs() == 8000L);
        check("恢复瞬间接续（无跳变）", c.now(9000L) == 1000L);

        // 4. 恢复后正常走：绝对 11000 -> 逻辑 3000（前进 2000）
        check("恢复后逻辑时间正常前进", c.now(11000L) == 3000L);

        // 5. 幂等：重复 pause/resume 不叠加
        c.pause(11000L); c.pause(12000L);
        c.resume(13000L); c.resume(14000L);
        check("重复 pause/resume 幂等", c.closedMs() == 10000L && c.now(14000L) == 4000L);

        // 6. 关键场景：换页暂停跨过 30s 周期边界，恢复不倒退
        SceneClockPolicy t = new SceneClockPolicy();
        // 火车在 life=23000（快到终点）
        long before = 23000L;
        float xBefore = trainX(t.now(before), 1280);
        // 换页停 8s（绝对 23000->31000），若用绝对时间 life 会从 23000 回绕到 1000（倒退）
        t.pause(before);
        t.resume(before + 8000L);
        long after = before + 8000L;
        float xFrozen = trainX(t.now(after), 1280); // 冻结后逻辑时间仍 23000
        float xAbsWrong = trainX(after, 1280);      // 绝对时间：31000%30000=1000，倒退
        check("冻结时钟：换页期间火车位置不倒退",
                xFrozen == xBefore && xAbsWrong < xBefore);

        // 7. 冻结期间不误入空档：暂停起点在 23000（在途），恢复后绝对时间 27000
        //    已进 24~30s 空档；绝对时间算法火车消失（"暂停一瞬"），冻结时钟仍在途。
        SceneClockPolicy g = new SceneClockPolicy();
        g.pause(23000L);
        g.resume(27000L);
        long gapNow = 27000L;
        check("冻结时钟：不会因空档期消失",
                trainX(g.now(gapNow), 1280) >= 0f && trainX(gapNow, 1280) < 0f);

        // 8. reset 复位
        g.reset();
        check("reset 复位", g.now(27000L) == 27000L && !g.isPaused() && g.closedMs() == 0L);

        // m671 关键：主页与负一屏共享一个 scene、各持一个计数。切页时新页先 resume、
        // 旧页后 pause（交错），最后一个持有者仍在跑，时钟不能冻结（否则火车回跳/停住）。
        SceneClockPolicy m = new SceneClockPolicy();
        m.resume(1000L);                       // 旧持有者（负一屏）在跑
        m.resume(2000L);                       // 新持有者（主页）先 resume
        m.pause(2500L);                        // 旧持有者后 pause（交错顺序）
        check("m671 · 交错时仍有持有者，时钟不冻结",
                !m.isPaused() && m.holders() == 1 && m.now(3000L) == 3000L);
        m.pause(4000L);                        // 最后一个持有者停 → 才冻结
        check("m671 · 最后一个持有者停才冻结",
                m.isPaused() && m.holders() == 0 && m.now(9000L) == 4000L);
        m.resume(9000L);                       // 回来 → 接续，不倒退
        check("m671 · 再回来接续不倒退",
                !m.isPaused() && m.now(9000L) == 4000L && m.closedMs() == 5000L);

        System.out.println("SUMMARY scene_clock " + pass + " " + fail);
        if (fail > 0) System.exit(1);
    }
}
