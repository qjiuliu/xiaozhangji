package com.jizhang.app;

import android.content.Context;

/**
 * 主题 = 一整套设计 token + 一套「零件形态」。七套主题不只是换颜色，
 * 行、图标、数字字面、按钮、弹层的形状都不一样，但整体布局不变：
 *
 *   organic  自然有机 ★默认 —— 圆角卡片 + 实心圆角图标 + 无衬线
 *   raw      原始结构感   —— 表格行（无卡片、细线）+ 方角描边图标 + 等宽字
 *   depth    纵深空间     —— 浮板（无描边、重投影）+ 圆形图标 + 蓝色光晕底
 *   maximal  编辑式极繁   —— 2dp 墨框 + 硬投影 + 行编号 + 衬线/套印
 *   neuro    软浮雕       —— 胶囊行 + 内凹图标 + 双向光影，无描边
 *   night    夜灯（暗色） —— 上沿高光浮起 + 发光数字，琥珀主色
 *   morandi  莫兰迪       —— 发丝线列表 + 圆形描边图标 + 放大字距
 */
public class Theme {

    private static final String PREFS = "jizhang";
    private static final String KEY = "theme";

    // ---- 行形态 ----
    public static final int ROW_CARD = 0;    // 圆角卡片（有机/纵深）
    public static final int ROW_TABLE = 1;   // 表格行：无卡片 + 上下细线（原始结构感）
    public static final int ROW_PILL = 2;    // 胶囊（软浮雕）
    public static final int ROW_HARD = 3;    // 2dp 描边 + 硬投影（极繁）
    public static final int ROW_HAIR = 4;    // 发丝线（莫兰迪）
    public static final int ROW_RISE = 5;    // 上沿高光浮起（夜灯）

    // ---- 图标形态 ----
    public static final int ICON_TILE = 0;    // 实心圆角块
    public static final int ICON_OUTLINE = 1; // 方角描边（原始结构感）
    public static final int ICON_CIRCLE = 2;  // 实心圆（纵深）
    public static final int ICON_RING = 3;    // 圆环描边（莫兰迪）
    public static final int ICON_INSET = 4;   // 内凹圆槽（软浮雕）

    // ---- 数字字面 ----
    public static final int NUM_SANS = 0;
    public static final int NUM_MONO = 1;
    public static final int NUM_SERIF = 2;

    // ---- 顶栏装饰线 ----
    public static final int LINE_NONE = 0;
    public static final int LINE_SPEC = 1;   // 橙色规格线（原始结构感）
    public static final int LINE_AMBER = 2;  // 琥珀发光线（夜灯）
    public static final int LINE_SPLIT = 3;  // 双色套印条（极繁）

    // ---- 画布纹理 ----
    public static final int TEX_NONE = 0;
    public static final int TEX_GRID = 1;    // 网格（原始结构感）
    public static final int TEX_DOTS = 2;    // 半调网点 + 斜纹（极繁）
    public static final int TEX_GLOW = 3;    // 径向光晕（纵深）

    public String id, name, desc;
    public boolean dark;
    public boolean flat;          // 卡片不用阴影，改用细线
    public boolean heroGradient;
    public boolean serif;
    public boolean frost;

    public int canvas, canvasBottom, surface, surface2, ink, muted, line, field;
    public int primary, primaryDeep, primarySoft;
    public int onPrimary, onPrimaryDim, onPrimarySoft;   // onPrimary = 按钮/选中态上的文字
    public int heroText, heroTextDim;                    // hero 上的文字（暗色主题会和 onPrimary 不同）
    public int income, incomeSoft, negative, ripple;
    public int heroTop, heroBottom;
    public int[] catBg = new int[4];
    public int[] catFg = new int[4];
    public float rHero, rCard, rButton, rChip, rField;
    public int cardElev;

    // ---- 零件形态 ----
    public int rowStyle = ROW_CARD;
    public int iconStyle = ICON_TILE;
    public int numFace = NUM_SANS;
    public int statusLine = LINE_NONE;
    public int texture = TEX_NONE;
    public boolean hardShadow = false;   // 硬投影（偏移实心影）
    public boolean dualShadow = false;   // 双向光影（左上白 / 右下暗）
    public boolean glow = false;         // 发光（夜灯）
    public boolean squareSheet = false;  // 弹层直角
    public boolean dashedRule = false;   // 分隔线用虚线
    public boolean rowNumbers = false;   // 行首编号 01/02
    public boolean outlineCat = false;   // 分类块用描边而不是填充

    public static Theme[] all() {
        return new Theme[]{organic(), raw(), depth(), maximal(), neuro(), night(), morandi()};
    }

    public static final String DEFAULT_ID = "organic";

    /** 老 id 一并接住（glass/soft/editorial 是上一版的主题），避免升级后白屏 */
    public static Theme byId(String id) {
        if (id == null) return organic();
        switch (id) {
            case "raw": return raw();
            case "depth": case "glass": return depth();
            case "maximal": case "editorial": return maximal();
            case "neuro": case "soft": return neuro();
            case "night": return night();
            case "morandi": return morandi();
            case "organic": default: return organic();
        }
    }

    public static Theme get(Context c) {
        return byId(c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, DEFAULT_ID));
    }

    public static void set(Context c, String id) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, id).apply();
    }

    /** 切换弹窗里的预览色块 */
    public int[] swatch() {
        return new int[]{heroTop, primary, income, catFg[0], canvas};
    }

    /** 数字字面：按主题选系统字体族 */
    public String numFamily() {
        if (numFace == NUM_MONO) return "monospace";
        if (numFace == NUM_SERIF) return "serif";
        return null;   // null = 用默认无衬线
    }

    private static Theme base(String id, String name, String desc) {
        Theme t = new Theme();
        t.id = id;
        t.name = name;
        t.desc = desc;
        return t;
    }

    private static void finish(Theme t) {
        t.flat = (t.rowStyle == ROW_TABLE || t.rowStyle == ROW_HAIR);
        t.heroGradient = t.heroTop != t.heroBottom;
        t.serif = t.numFace == NUM_SERIF;
        t.frost = false;
        t.outlineCat = (t.iconStyle == ICON_RING || t.iconStyle == ICON_OUTLINE || t.iconStyle == ICON_INSET);
    }

    // ------------------------------------------------------------ 1 自然有机（基线）
    private static Theme organic() {
        Theme t = base("organic", "自然有机", "陶土 + 鼠尾草 + 暖沙底，圆角最大");
        t.canvas = 0xFFF5F1E8;
        t.canvasBottom = 0;
        t.surface = 0xFFFFFDF8;
        t.surface2 = 0xFFEDE5D7;
        t.ink = 0xFF2E2A24;
        t.muted = 0xFF7A7063;
        t.line = 0xFFE4DBCC;
        t.field = 0xFFF0E9DD;
        t.primary = 0xFFB25E36;
        t.primaryDeep = 0xFF6B7C5C;
        t.primarySoft = 0xFFF4E4D9;
        t.onPrimary = 0xFFFFFFFF;
        t.onPrimaryDim = 0xFFFFF5EF;
        t.onPrimarySoft = 0xFFFFFFFF;
        t.heroText = 0xFFFFFFFF;
        t.heroTextDim = 0xFFFFF5EF;
        t.income = 0xFF57734F;
        t.incomeSoft = 0xFFE5EBDE;
        t.negative = 0xFFB4443C;
        t.ripple = 0x222E2A24;
        t.heroTop = 0xFFB25E36;
        t.heroBottom = 0xFF6B7C5C;
        t.catBg = new int[]{0xFFF7E4D6, 0xFFE9EEE2, 0xFFF3E3E7, 0xFFEDE7DC};
        t.catFg = new int[]{0xFFA8562F, 0xFF4F6B4A, 0xFF96495C, 0xFF6B6255};
        t.rHero = 30; t.rCard = 24; t.rButton = 20; t.rChip = 16; t.rField = 18;
        t.cardElev = 2;
        t.rowStyle = ROW_CARD; t.iconStyle = ICON_TILE; t.numFace = NUM_SANS;
        finish(t);
        return t;
    }

    // ------------------------------------------------------------ 2 原始结构感
    private static Theme raw() {
        Theme t = base("raw", "原始结构感", "表格行 + 等宽字 + 网格底 + 方角描边");
        t.canvas = 0xFFEFF1EF;
        t.canvasBottom = 0xFFE9ECEA;
        t.surface = 0xFFF8F9F7;
        t.surface2 = 0xFFE6E9E6;
        t.ink = 0xFF14171A;
        t.muted = 0xFF5D6469;
        t.line = 0x2E14171A;
        t.field = 0xFFE9ECEA;
        t.primary = 0xFFCF3D00;
        t.primaryDeep = 0xFF14171A;
        t.primarySoft = 0xFFF7E3D8;
        t.onPrimary = 0xFFFFFFFF;
        t.onPrimaryDim = 0xFFE9EBED;
        t.onPrimarySoft = 0xFFFFFFFF;
        t.heroText = 0xFFFFFFFF;
        t.heroTextDim = 0xFFD8DCDE;
        t.income = 0xFF1F6B4A;
        t.incomeSoft = 0xFFDFEAE3;
        t.negative = 0xFFB33A12;
        t.ripple = 0x1414171A;
        t.heroTop = 0xFF14171A;
        t.heroBottom = 0xFF14171A;
        t.catBg = new int[]{0xFFF1E3DA, 0xFFE2EAE6, 0xFFEDE4EA, 0xFFE7E9E8};
        t.catFg = new int[]{0xFFA03B12, 0xFF3F6B5A, 0xFF7A4360, 0xFF5D6469};
        t.rHero = 8; t.rCard = 12; t.rButton = 10; t.rChip = 8; t.rField = 10;
        t.cardElev = 1;
        t.rowStyle = ROW_TABLE; t.iconStyle = ICON_OUTLINE; t.numFace = NUM_MONO;
        t.statusLine = LINE_SPEC; t.texture = TEX_GRID; t.squareSheet = true; t.dashedRule = true;
        finish(t);
        return t;
    }

    // ------------------------------------------------------------ 3 纵深空间
    private static Theme depth() {
        Theme t = base("depth", "纵深空间", "浮板 + 长投影 + 圆形图标 + 蓝色光晕");
        t.canvas = 0xFFF2F4F8;
        t.canvasBottom = 0xFFE9EEF8;
        t.surface = 0xFFFFFFFF;
        t.surface2 = 0xFFE9EDF7;
        t.ink = 0xFF101527;
        t.muted = 0xFF5D6683;
        t.line = 0x1A101527;
        t.field = 0xFFEDF0F8;
        t.primary = 0xFF2B5CFF;
        t.primaryDeep = 0xFF1B3BFF;
        t.primarySoft = 0xFFE3E9FF;
        t.onPrimary = 0xFFFFFFFF;
        t.onPrimaryDim = 0xFFDCE4FF;
        t.onPrimarySoft = 0xFFFFFFFF;
        t.heroText = 0xFFFFFFFF;
        t.heroTextDim = 0xFFDCE4FF;
        t.income = 0xFF0F7A6B;
        t.incomeSoft = 0xFFDDEFEC;
        t.negative = 0xFFD93A2B;
        t.ripple = 0x1A101527;
        t.heroTop = 0xFF2B5CFF;
        t.heroBottom = 0xFF1B3BFF;
        t.catBg = new int[]{0xFFF3E7D6, 0xFFDFEAF5, 0xFFF1E1ED, 0xFFE8EAF1};
        t.catFg = new int[]{0xFF9A5A18, 0xFF26608E, 0xFF8A3F73, 0xFF5D6683};
        t.rHero = 24; t.rCard = 18; t.rButton = 16; t.rChip = 12; t.rField = 14;
        t.cardElev = 10;
        t.rowStyle = ROW_CARD; t.iconStyle = ICON_CIRCLE; t.numFace = NUM_SANS;
        t.texture = TEX_GLOW;
        finish(t);
        return t;
    }

    // ------------------------------------------------------------ 4 编辑式极繁
    private static Theme maximal() {
        Theme t = base("maximal", "编辑式极繁", "2dp 墨框 + 硬投影 + 行编号 + 衬线套印");
        t.canvas = 0xFFF3EFE6;
        t.canvasBottom = 0xFFEFE8DA;
        t.surface = 0xFFFFFCF4;
        t.surface2 = 0xFFEAE3D4;
        t.ink = 0xFF14110C;
        t.muted = 0xFF5E574A;
        t.line = 0xFF14110C;
        t.field = 0xFFEFE9DC;
        t.primary = 0xFFFF3B00;
        t.primaryDeep = 0xFF1B3BFF;
        t.primarySoft = 0xFFFFE0D2;
        t.onPrimary = 0xFF14110C;      // 黑字压在亮橙上
        t.onPrimaryDim = 0xFF3A2E20;
        t.onPrimarySoft = 0xFF14110C;
        t.heroText = 0xFFFFFCF4;
        t.heroTextDim = 0xFFE4D8C6;
        t.income = 0xFF1B5B3A;
        t.incomeSoft = 0xFFDFEAE2;
        t.negative = 0xFFC42A00;
        t.ripple = 0x1A14110C;
        t.heroTop = 0xFF14110C;
        t.heroBottom = 0xFF14110C;
        t.catBg = new int[]{0xFFFFD9C9, 0xFFD9E0FF, 0xFFF6D9EA, 0xFFE8E2D4};
        t.catFg = new int[]{0xFFC42A00, 0xFF1B3BFF, 0xFF8A2B6B, 0xFF5E574A};
        t.rHero = 6; t.rCard = 8; t.rButton = 8; t.rChip = 6; t.rField = 8;
        t.cardElev = 0;
        t.rowStyle = ROW_HARD; t.iconStyle = ICON_TILE; t.numFace = NUM_SERIF;
        t.statusLine = LINE_SPLIT; t.texture = TEX_DOTS; t.squareSheet = true;
        t.hardShadow = true; t.rowNumbers = true;
        finish(t);
        return t;
    }

    // ------------------------------------------------------------ 5 软浮雕
    private static Theme neuro() {
        Theme t = base("neuro", "软浮雕", "同一个灰 + 两道光，胶囊行与内凹图标");
        t.canvas = 0xFFE7E9EE;
        t.canvasBottom = 0xFFE7E9EE;
        t.surface = 0xFFEAECF1;
        t.surface2 = 0xFFE3E6EC;
        t.ink = 0xFF2C303B;
        t.muted = 0xFF5F6673;
        t.line = 0xE6FFFFFF;
        t.field = 0xFFE7E9EE;
        t.primary = 0xFF4A6AE8;
        t.primaryDeep = 0xFF3A55C8;
        t.primarySoft = 0xFFE4E8F4;
        t.onPrimary = 0xFFFFFFFF;
        t.onPrimaryDim = 0xFFDFE4F5;
        t.onPrimarySoft = 0xFFFFFFFF;
        t.heroText = 0xFF2C303B;       // 同色底 → hero 用深字
        t.heroTextDim = 0xFF5F6673;
        t.income = 0xFF2F7D5B;
        t.incomeSoft = 0xFFE0EAE5;
        t.negative = 0xFFC0392B;
        t.ripple = 0x1A2C303B;
        t.heroTop = 0xFFE7E9EE;
        t.heroBottom = 0xFFE7E9EE;
        t.catBg = new int[]{0xFFF3E5DD, 0xFFE2EAE7, 0xFFEFE6EE, 0xFFE4E7ED};
        t.catFg = new int[]{0xFFB4633A, 0xFF3E6E60, 0xFF7A5570, 0xFF5F6673};
        t.rHero = 28; t.rCard = 22; t.rButton = 18; t.rChip = 16; t.rField = 18;
        t.cardElev = 0;
        t.rowStyle = ROW_PILL; t.iconStyle = ICON_INSET; t.numFace = NUM_SANS;
        t.dualShadow = true;
        finish(t);
        return t;
    }

    // ------------------------------------------------------------ 6 夜灯（暗色）
    private static Theme night() {
        Theme t = base("night", "夜灯", "暖黑底 + 琥珀主色，上沿高光浮起");
        t.dark = true;
        t.canvas = 0xFF1A1918;
        t.canvasBottom = 0xFF161514;
        t.surface = 0xFF242220;
        t.surface2 = 0xFF2C2A27;
        t.ink = 0xFFEDE8E1;
        t.muted = 0xFFA79E92;
        t.line = 0x1AFFFFFF;
        t.field = 0xFF2A2825;
        t.primary = 0xFFD98A4A;
        t.primaryDeep = 0xFFB26B33;
        t.primarySoft = 0xFF3A2C22;
        t.onPrimary = 0xFF1A1918;      // 深字压在琥珀上
        t.onPrimaryDim = 0xFF3A2A1E;
        t.onPrimarySoft = 0xFF1A1918;
        t.heroText = 0xFFFFF4E6;
        t.heroTextDim = 0xFFD6C4AE;
        t.income = 0xFF6FBF8F;
        t.incomeSoft = 0xFF24332B;
        t.negative = 0xFFE2766A;
        t.ripple = 0x1AFFFFFF;
        t.heroTop = 0xFF332A22;
        t.heroBottom = 0xFF232019;
        t.catBg = new int[]{0xFF3A2E22, 0xFF223330, 0xFF352430, 0xFF2C2A26};
        t.catFg = new int[]{0xFFE08A4E, 0xFF79B8A8, 0xFFC88BB0, 0xFFA79E92};
        t.rHero = 22; t.rCard = 18; t.rButton = 16; t.rChip = 12; t.rField = 14;
        t.cardElev = 8;
        t.rowStyle = ROW_RISE; t.iconStyle = ICON_TILE; t.numFace = NUM_SANS;
        t.statusLine = LINE_AMBER; t.glow = true;
        finish(t);
        return t;
    }

    // ------------------------------------------------------------ 7 莫兰迪
    private static Theme morandi() {
        Theme t = base("morandi", "莫兰迪", "玫瑰 + 灰绿，发丝线列表与圆形描边图标");
        t.canvas = 0xFFEFEAE7;
        t.canvasBottom = 0xFFE9E3DF;
        t.surface = 0xFFFFFDFC;
        t.surface2 = 0xFFEAE4E0;
        t.ink = 0xFF3A3735;
        t.muted = 0xFF7C7570;
        t.line = 0xFFE4DDD8;
        t.field = 0xFFF2EDEA;
        t.primary = 0xFF8E6A61;
        t.primaryDeep = 0xFF63756A;
        t.primarySoft = 0xFFF2E7E2;
        t.onPrimary = 0xFFFFFFFF;
        t.onPrimaryDim = 0xFFF0E4DE;
        t.onPrimarySoft = 0xFFFFFFFF;
        t.heroText = 0xFFFFFFFF;
        t.heroTextDim = 0xFFF0E4DE;
        t.income = 0xFF5D7F68;
        t.incomeSoft = 0xFFE6EDE7;
        t.negative = 0xFFA85C55;
        t.ripple = 0x1A3A3735;
        t.heroTop = 0xFF8E6A61;
        t.heroBottom = 0xFF63756A;
        t.catBg = new int[]{0xFFF4E9E4, 0xFFE6EEEA, 0xFFF1E7EE, 0xFFEDE8E4};
        t.catFg = new int[]{0xFF8E6A61, 0xFF5F7A72, 0xFF8A6A80, 0xFF7C7570};
        t.rHero = 18; t.rCard = 14; t.rButton = 12; t.rChip = 10; t.rField = 12;
        t.cardElev = 2;
        t.rowStyle = ROW_HAIR; t.iconStyle = ICON_RING; t.numFace = NUM_SANS;
        t.dashedRule = false;
        finish(t);
        return t;
    }
}
