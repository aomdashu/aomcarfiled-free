import cn.aomcarfiled.data.CameraLightPolicy;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * m652：①巡航多方向红绿灯（CameraLightInfo / lightsData）新字段解析；
 *       ②主页导航卡巡航态无条件不亮（避免空卡）。
 */
public final class CameraLightCheck {
    private static int pass = 0, fail = 0;

    private static void check(String name, boolean ok) {
        if (ok) { pass++; System.out.println("PASS " + name); }
        else { fail++; System.out.println("FAIL " + name); }
    }

    private static String src(String rel) {
        try {
            return new String(Files.readAllBytes(Paths.get(rel)), StandardCharsets.UTF_8);
        } catch (Throwable t) {
            return "";
        }
    }

    public static void main(String[] args) {
        // ① CameraLightInfo{...} 文本解析
        CameraLightPolicy.Light l = new CameraLightPolicy.Light();
        boolean ok = CameraLightPolicy.parseText(
                "CameraLightInfo{direction=1,status=4,countDown=15}", l);
        check("CameraLightInfo 文本解析成功", ok);
        check("direction=1 → 左灯位(0)", l.dir == 0);
        check("status=4 原样保留（归一交给 normalizeLightStatus）", l.status == 4);
        check("countDown=15 读出", l.seconds == 15);

        // ② JSON/键值形态 + 别名（dir/status/countdown、c/d/e）
        CameraLightPolicy.Light j = new CameraLightPolicy.Light();
        boolean ok2 = CameraLightPolicy.parseText(
                "{\"dir\":2,\"status\":1,\"countdown\":9}", j);
        check("JSON 键值形态解析成功", ok2);
        check("dir=2 → 右灯位(2)", j.dir == 2);
        check("status=1 红", j.status == 1);
        CameraLightPolicy.Light a = new CameraLightPolicy.Light();
        CameraLightPolicy.parseText("c=4,d=4,e=20", a);
        check("别名 c/d/e 解析", a.dir == 1 && a.status == 4 && a.seconds == 20);

        // ③ 方向归一（报告 §4.2：掉头0/左1/右2-3/直4/斜5-8/未知999）
        check("掉头0→直行", CameraLightPolicy.normalizeDir(0) == 1);
        check("左1→左", CameraLightPolicy.normalizeDir(1) == 0);
        check("右2/3→右", CameraLightPolicy.normalizeDir(2) == 2
                && CameraLightPolicy.normalizeDir(3) == 2);
        check("直行4→直", CameraLightPolicy.normalizeDir(4) == 1);
        check("斜向5~8→直行兜底", CameraLightPolicy.normalizeDir(5) == 1
                && CameraLightPolicy.normalizeDir(8) == 1);
        check("未知999→-1（不用）", CameraLightPolicy.normalizeDir(999) == -1);

        // m662：高德定制巡航广播 lightsData JSON 数组（左/直多灯）
        CameraLightPolicy.DirLights dl = new CameraLightPolicy.DirLights();
        boolean ok3 = CameraLightPolicy.parseLightsArray(
                "[{\"status\":1,\"countdown\":12,\"dir\":1,\"waitNum\":0,\"showType\":0},"
                        + "{\"status\":0,\"countdown\":9,\"dir\":2,\"waitNum\":0,\"showType\":0}]", dl);
        check("m662 lightsData JSON 数组解析出两盏灯", ok3 && dl.any
                && dl.slots[0].status == 1 && dl.slots[0].seconds == 12
                && dl.slots[1].status == 0 && dl.slots[1].seconds == 9);
        check("m662 方向 1左 / 2直 / 3右",
                CameraLightPolicy.cameraDirToSlot(1) == 0
                        && CameraLightPolicy.cameraDirToSlot(2) == 1
                        && CameraLightPolicy.cameraDirToSlot(3) == 2);
        check("m662 原始灯态 0红 / 1绿",
                CameraLightPolicy.normalizeCameraStatus(0) == 1
                        && CameraLightPolicy.normalizeCameraStatus(1) == 4);

        // ④ NavCardStore 接线：新字段接入 + 巡航否决恢复无条件
        String store = src("app/src/main/java/cn/aomcarfiled/data/NavCardStore.java");
        check("m662 注册高德定制巡航灯广播",
                store.contains("com.littlepanda.action.AMAP_CRUISE_TRAFFIC_LIGHT")
                        && store.contains("filter.addAction(ACTION_CRUISE_LIGHTS)"));
        check("m662 巡航灯逐方向写入并重绘",
                store.contains("CameraLightPolicy.parseLightsArray(camText, dirLights)")
                        && store.contains("sDirStatus[i]") && store.contains("customLightAction"));
        check("m665 接入格律巡航灯协议（lights 键）",
                store.contains("com.zx.carlauncher.CRUISE_LIGHTS")
                        && store.contains("filter.addAction(ACTION_ZX_CRUISE_LIGHTS)")
                        && store.contains("extras.get(\"lights\")"));
        check("m676 三灯位读秒走无补偿口径",
                store.contains("NavLightPolicy.countdownAtNoLag(sDirStatus[slot]")
                        && store.contains("NavLightPolicy.visibleStatusNoLag(sDirStatus[slot]"));
        check("apply 接入 lightsData/CameraLightInfo",
                store.contains("CameraLightPolicy.parseText(camText, cam)")
                        && store.contains("\"lightsData\", \"LIGHTS_DATA\""));
        check("新字段灯态走 normalizeLightStatus 同一口径",
                store.contains("lightStatus = normalizeLightStatus(cam.status)"));
        check("cameraPayload 计入 lightPayload（触发重绘）",
                store.contains("boolean lightPayload = cameraPayload"));
        check("主页导航卡巡航态无条件不亮（巡航空卡修复）",
                store.contains("if (sCruising) return false;")
                        && !store.contains("if (sCruising && !content) return false;"));

        System.out.println("SUMMARY camera_light " + pass + " " + fail);
        if (fail > 0) System.exit(1);
    }
}
