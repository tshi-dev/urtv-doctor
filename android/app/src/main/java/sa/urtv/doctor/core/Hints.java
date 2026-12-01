package sa.urtv.doctor.core;

import java.util.List;

/**
 * The one short line under a problem row that says why: fixed words (at most 8, no technical words), keyed by the check
 * and the start of its reason code. Never network text. Snapshot: contract/fixtures/hint-catalogue.txt.
 */
public final class Hints {
    private Hints() { }

    /** {check id, reason prefix ("" for any), words}; the first match wins */
    public static final String[][] ALL = {
        {"A1", "other_key", "نسخة من تطبيقاتنا مو من عندنا"},
        {"A1", "mismatch", "تطبيقاتنا مو على نفس التحديث"},
        {"A1", "", "فيه تحديث أحدث لتطبيقاتنا"},
        {"D1", "", "نظام التلفزيون قديم على تطبيقاتنا"},
        {"D2", "", "عارض الصفحات في التلفزيون قديم"},
        {"D3", "", "التلفزيون ما يعرض بعض الصفحات صح"},
        {"H1", "", "ما فيه واجهة رئيسية مختارة"},
        {"H2", "", "الواجهة الرئيسية مو واجهتنا"},
        {"H3", "wizard_home", "معالج إعداد Google ما زال يقدر يصير الرئيسية"},
        {"H3", "", "إعداد التلفزيون الأول ما خلص"},
        {"H4", "", "واجهة التلفزيون الأصلية ترجع بعد التشغيل"},
        {"H5", "", "فيه واجهة ثانية تزاحم واجهتنا"},
        {"H6", "", "ما لقينا صفحة اختيار الواجهة"},
        {"H7", "home_stuck", "زر الرئيسية يعلّق"},
        {"H7", "", "زر الرئيسية يفتح واجهة ثانية"},
        {"K1", "stuck", "زر في الريموت يعلّق"},
        {"K1", "repeated", "الريموت يكرر الضغطة"},
        {"K1", "", "بعض أزرار الريموت ما وصلت"},
        {"K2", "", "الريموت يتأخر في الاستجابة"},
        {"K4", "", "تطبيق ثاني ياخذ أزرار الريموت"},
        {"N1", "offline", "التلفزيون مو متصل بالإنترنت"},
        {"N1", "", "الواي فاي ضعيف عند التلفزيون"},
        {"N2", "captive", "الشبكة تطلب تسجيل دخول"},
        {"N2", "", "الشبكة متصلة بس ما فيه إنترنت"},
        {"N3", "", "بعض المواقع بطيئة أو ما تفتح"},
        {"P1", "no_voice", "البحث بالصوت مو موجود"},
        {"P1", "", "تطبيق مهم في التلفزيون موقف"},
        {"Q1", "", "الإذاعة ما تشتغل زين"},
        {"S1", "lite_off", "«الوضع الخفيف» مطفي"},
        {"S1", "", "ذاكرة التلفزيون قليلة"},
        {"S2", "", "التلفزيون مشغول أو جهازه ضعيف"},
        {"S4", "", "المساحة شبه خلصت"},
        {"S5", "", "التلفزيون حار"},
        {"S7", "", "الحركة على الشاشة تتقطع"},
        {"S8", "", "حركة الشاشة بطيئة"},
        {"T1", "zone", "المنطقة الزمنية مو مضبوطة"},
        {"T1", "", "ساعة التلفزيون مو مضبوطة"},
        {"U1", "unmountable", "التلفزيون ما يقرأ الفلاشة"},
        {"U1", "", "الفلاشة ما تبين في التلفزيون"},
        {"V1", "never", "شاشة التوقف ما اشتغلت أبد"},
        {"V1", "other_dream", "شاشة توقف ثانية مختارة"},
        {"V1", "", "شاشة التوقف تتغير لحالها"},
    };

    /** the words for one check's reason, or null */
    public static String of(String id, String why) {
        for (String[] h : ALL) if (h[0].equals(id) && (why != null && why.startsWith(h[1]))) return h[2];
        return null;
    }

    /** a problem row's why: its first FAIL's words, else its first WARN's; null when none has words */
    public static String forClass(List<Check> checks, String classId) {
        for (String verdict : new String[] {Check.FAIL, Check.WARN}) {
            for (String id : Classes.checksOf(classId)) {
                Check c = Rules.find(checks, id);
                if (c == null || !verdict.equals(c.verdict)) continue;
                String w = of(id, c.why);
                if (w != null) return w;
            }
        }
        return null;
    }
}
