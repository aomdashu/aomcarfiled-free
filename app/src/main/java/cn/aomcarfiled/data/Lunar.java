package cn.aomcarfiled.data;

import java.util.Calendar;

/**
 * 公历 → 农历换算（查表法，数据 1900–2100）。
 *
 * 为什么不用 ICU 的 ChineseCalendar：android.icu 要 API 24，目标车机是 23。
 * 为什么不用库：整个项目零依赖的约定不能为一个换算破例。查表算法 200 行内解决，
 * 表是社区校对过二十年的经典数据（jjonline/calendar.js 同源），1900–2100 全覆盖。
 *
 * 表项编码：低 4 位 = 闰月月份（0 = 无闰月）；0x10000 = 闰月是否大月（30 天）；
 * 0x8000 往右 12 位依次是正月到腊月，1 = 大月 30 天，0 = 小月 29 天。
 */
public final class Lunar {

    public static final class Date {
        public final int year;        // 农历年（干支年用）
        public final int month;       // 1..12
        public final int day;         // 1..30
        public final boolean leap;    // 是否闰月
        public final String monthName;
        public final String dayName;
        public final String yearName; // 干支 + 生肖，如「丙午·马」
        /** 今日节日，没有为空串。 */
        public final String festival;

        Date(int year, int month, int day, boolean leap,
             String monthName, String dayName, String yearName, String festival) {
            this.year = year;
            this.month = month;
            this.day = day;
            this.leap = leap;
            this.monthName = monthName;
            this.dayName = dayName;
            this.yearName = yearName;
            this.festival = festival;
        }

        /** 「九月」「闰四月」这样短的一个词。 */
        public String monthText() {
            return (leap ? "闰" : "") + monthName + "月";
        }
    }

    private static final int[] INFO = {
            0x04bd8, 0x04ae0, 0x0a570, 0x054d5, 0x0d260, 0x0d950, 0x16554, 0x056a0, 0x09ad0, 0x055d2, //1900-1909
            0x04ae0, 0x0a5b6, 0x0a4d0, 0x0d250, 0x1d255, 0x0b540, 0x0d6a0, 0x0ada2, 0x095b0, 0x14977, //1910-1919
            0x04970, 0x0a4b0, 0x0b4b5, 0x06a50, 0x06d40, 0x1ab54, 0x02b60, 0x09570, 0x052f2, 0x04970, //1920-1929
            0x06566, 0x0d4a0, 0x0ea50, 0x06e95, 0x05ad0, 0x02b60, 0x186e3, 0x092e0, 0x1c8d7, 0x0c950, //1930-1939
            0x0d4a0, 0x1d8a6, 0x0b550, 0x056a0, 0x1a5b4, 0x025d0, 0x092d0, 0x0d2b2, 0x0a950, 0x0b557, //1940-1949
            0x06ca0, 0x0b550, 0x15355, 0x04da0, 0x0a5b0, 0x14573, 0x052b0, 0x0a9a8, 0x0e950, 0x06aa0, //1950-1959
            0x0aea6, 0x0ab50, 0x04b60, 0x0aae4, 0x0a570, 0x05260, 0x0f263, 0x0d950, 0x05b57, 0x056a0, //1960-1969
            0x096d0, 0x04dd5, 0x04ad0, 0x0a4d0, 0x0d4d4, 0x0d250, 0x0d558, 0x0b540, 0x0b6a0, 0x195a6, //1970-1979
            0x095b0, 0x049b0, 0x0a974, 0x0a4b0, 0x0b27a, 0x06a50, 0x06d40, 0x0af46, 0x0ab60, 0x09570, //1980-1989
            0x04af5, 0x04970, 0x064b0, 0x074a3, 0x0ea50, 0x06b58, 0x055c0, 0x0ab60, 0x096d5, 0x092e0, //1990-1999
            0x0c960, 0x0d954, 0x0d4a0, 0x0da50, 0x07552, 0x056a0, 0x0abb7, 0x025d0, 0x092d0, 0x0cab5, //2000-2009
            0x0a950, 0x0b4a0, 0x0baa4, 0x0ad50, 0x055d9, 0x04ba0, 0x0a5b0, 0x15176, 0x052b0, 0x0a930, //2010-2019
            0x07954, 0x06aa0, 0x0ad50, 0x05b52, 0x04b60, 0x0a6e6, 0x0a4e0, 0x0d260, 0x0ea65, 0x0d530, //2020-2029
            0x05aa0, 0x076a3, 0x096d0, 0x04afb, 0x04ad0, 0x0a4d0, 0x1d0b6, 0x0d250, 0x0d520, 0x0dd45, //2030-2039
            0x0b5a0, 0x056d0, 0x055b2, 0x049b0, 0x0a577, 0x0a4b0, 0x0aa50, 0x1b255, 0x06d20, 0x0ada0, //2040-2049
            0x14b63, 0x09370, 0x049f8, 0x04970, 0x064b0, 0x168a6, 0x0ea50, 0x06b20, 0x1a6c4, 0x0aae0, //2050-2059
            0x0a2e0, 0x0d2e3, 0x0c960, 0x0d557, 0x0d4a0, 0x0da50, 0x05d55, 0x056a0, 0x0a6d0, 0x055d4, //2060-2069
            0x052d0, 0x0a9b8, 0x0a950, 0x0b4a0, 0x0b6a6, 0x0ad50, 0x055a0, 0x0aba4, 0x0a5b0, 0x052b0, //2070-2079
            0x0b273, 0x06930, 0x07337, 0x06aa0, 0x0ad50, 0x14b55, 0x04b60, 0x0a570, 0x054e4, 0x0d160, //2080-2089
            0x0e968, 0x0d520, 0x0daa0, 0x16aa6, 0x056d0, 0x04ae0, 0x0a9d4, 0x0a2d0, 0x0d150, 0x0f252, //2090-2099
            0x0d520                                                                                    //2100
    };

    private static final String[] MONTH = {"正", "二", "三", "四", "五", "六", "七", "八", "九", "十", "冬", "腊"};
    private static final String[] NUM = {"", "一", "二", "三", "四", "五", "六", "七", "八", "九", "十"};
    private static final String[] GAN = {"甲", "乙", "丙", "丁", "戊", "己", "庚", "辛", "壬", "癸"};
    private static final String[] ZHI = {"子", "丑", "寅", "卯", "辰", "巳", "午", "未", "申", "酉", "戌", "亥"};
    private static final String[] ZODIAC = {"鼠", "牛", "虎", "兔", "龙", "蛇", "马", "羊", "猴", "鸡", "狗", "猪"};

    private Lunar() {}

    /** 1900-01-31 = 农历 1900 年正月初一。 */
    private static Calendar base() {
        Calendar b = Calendar.getInstance();
        b.clear();
        b.set(1900, Calendar.JANUARY, 31);
        return b;
    }

    /** 农历 y 年全年天数（含闰月）。 */
    private static int yearDays(int y) {
        int sum = 348;
        // 0x8000（正月）一路移到 0x10（腊月）：循环条件是 > 0x8，写成 > 0x10 会漏掉腊月，
        // 每年短一天，腊月三十之前的日子全部错位 —— 这里曾经错过
        for (int m = 0x8000; m > 0x08; m >>= 1) {
            sum += (INFO[y - 1900] & m) != 0 ? 1 : 0;
        }
        return sum + leapDays(y);
    }

    /** 农历 y 年闰哪个月，0 = 不闰。 */
    private static int leapMonth(int y) {
        return INFO[y - 1900] & 0x0f;
    }

    /** 农历 y 年闰月的天数，不闰为 0。 */
    private static int leapDays(int y) {
        return leapMonth(y) == 0 ? 0 : ((INFO[y - 1900] & 0x10000) != 0 ? 30 : 29);
    }

    /** 农历 y 年 m 月（1..12）天数。 */
    private static int monthDays(int y, int m) {
        return (INFO[y - 1900] & (0x10000 >> m)) != 0 ? 30 : 29;
    }

    public static Date from(Calendar solar) {
        Calendar base = base();
        long offsetMs = solar.getTimeInMillis() - base.getTimeInMillis();
        int offset = (int) (offsetMs / 86400000L);
        if (offset < 0) return null;   // 1900-01-31 之前不支持，直接给 null，调用方显示 "--"

        int y = 1900;
        int temp = 0;
        while (y < 2101 && offset > 0) {
            temp = yearDays(y);
            offset -= temp;
            y++;
        }
        if (offset < 0) {
            offset += temp;
            y--;
        }
        int lunarYear = y;

        int leap = leapMonth(lunarYear);
        boolean isLeap = false;
        int m = 1;
        while (m < 13 && offset > 0) {
            if (leap > 0 && m == leap + 1 && !isLeap) {
                --m;
                isLeap = true;
                temp = leapDays(lunarYear);
            } else {
                temp = monthDays(lunarYear, m);
            }
            if (isLeap && m == leap + 1) isLeap = false;
            offset -= temp;
            m++;
        }
        /*
         * 闰月的两个边界，少一个都会错一天：
         *  · 恰好落在闰月初一（offset==0）—— m 停在闰月的下一个月，要收回闰月本身；
         *  · 闰月刚好耗尽后的初一 —— 循环里 isLeap 还是 true，要翻回来。
         */
        if (offset == 0 && leap > 0 && m == leap + 1) {
            if (isLeap) {
                isLeap = false;
            } else {
                isLeap = true;
                m--;
            }
        }
        if (offset < 0) {
            offset += temp;
            m--;
        }
        int lunarMonth = m;
        int lunarDay = offset + 1;

        String fest = festival(lunarYear, lunarMonth, lunarDay, isLeap, solar);
        return new Date(lunarYear, lunarMonth, lunarDay, isLeap,
                MONTH[lunarMonth - 1], dayName(lunarDay), yearName(lunarYear), fest);
    }

    private static String dayName(int d) {
        if (d == 10) return "初十";
        if (d == 20) return "二十";
        if (d == 30) return "三十";
        int s = d / 10;
        if (s == 0) return "初" + NUM[d];
        if (s == 1) return "十" + NUM[d % 10];
        if (s == 2) return "廿" + NUM[d % 10];
        return "卅" + NUM[d % 10];
    }

    private static String yearName(int y) {
        int i = (y - 4) % 10;
        int j = (y - 4) % 12;
        if (i < 0) i += 10;
        if (j < 0) j += 12;
        return GAN[i] + ZHI[j] + "·" + ZODIAC[j];
    }

    /**
     * 节日：农历六个大的 + 公历三个，车机上够用。除夕 = 腊月的最后一天。
     * 闰腊月极端情况（2100 年内只出现在 2033 年的闰十一月，不碰腊月）不特判。
     */
    private static String festival(int y, int m, int d, boolean leap, Calendar solar) {
        if (!leap) {
            if (m == 1 && d == 1) return "春节";
            if (m == 1 && d == 15) return "元宵";
            if (m == 5 && d == 5) return "端午";
            if (m == 7 && d == 7) return "七夕";
            if (m == 8 && d == 15) return "中秋";
            if (m == 9 && d == 9) return "重阳";
            if (m == 12 && d == 8) return "腊八";
            if (m == 12 && d == monthDays(y, 12)) return "除夕";
        }
        int sm = solar.get(Calendar.MONTH) + 1;
        int sd = solar.get(Calendar.DAY_OF_MONTH);
        if (sm == 1 && sd == 1) return "元旦";
        if (sm == 5 && sd == 1) return "劳动节";
        if (sm == 10 && sd == 1) return "国庆节";
        return "";
    }
}
