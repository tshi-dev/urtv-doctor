# الخصوصية: «فحص تلفزيونك»

**بالعربي أولًا. English below.**

## وش يسوي الفحص

- يقرأ ويقيس بس. ما يغيّر أي إعداد، ولا يطفّي أو يشغّل تطبيق، ولا يثبّت شي، ولا يطلب صلاحية وهو شغّال.
- الصلاحيات اللي يطلبها عند التثبيت عادية: الإنترنت، حالة الشبكة، وحالة الواي فاي (عشان قوة الإشارة بس، في أندرويد ٩ وأقدم)، و«بعد تشغيل
  الجهاز» (عشان الفحص بعد إعادة التشغيل، وما يسوي شي إلا إذا وافقت عليه).

## اللي نرسله (بعد موافقتك بس)

- نوع التلفزيون ونسخة أندرويد.
- نسخ تطبيقاتنا (UrTV) إذا كانت مثبّتة.
- نتيجة كل فحص بالأرقام (مثل: قوة إشارة الواي فاي، سرعة الأزرار، المساحة الفاضية).
- رقم عشوائي يخص هذا التثبيت (ينمسح إذا حذفت التطبيق)، عشان نعرف إذا التقرير تكرّر.
- المدينة: بس إذا وافقت عليها، وهي مطفية من الأساس.
- حمل التلفزيون وقت الفحص: الذاكرة الكلية والفاضية، ونسبة انشغال المعالج (إذا سمح أندرويد)، عدد التطبيقات الشغّالة، ومدة تشغيل التلفزيون،
  وإذا تطبيقاتنا شغّالة. وأكثر ٥ تطبيقات تاخذ ذاكرة في أندرويد القديم بس، واللي برا قائمتنا يروح باسم «other» بدون اسمه.
- إذا كان التلفزيون فيه UrTV وفحصته قبل ما تثبّته: رمز ذاك التقرير مع أول تقرير بعد التثبيت، عشان نقارن نفس التلفزيون قبل وبعد.

## الفحص بعد إعادة التشغيل

إذا UrTV مثبّت، تسألك شاشة الموافقة سطر زيادة: «ونشيك مرتين بعد أول إعادة تشغيل» (مفعّل من الأساس، وتقدر تطفّيه هناك أو من شاشة
الخصوصية). إذا خليته مفعّل وأرسلت التقرير: أول ما يشتغل التلفزيون بعد إعادة تشغيل، وبعدها بعشر دقايق تقريبًا، نشوف أي شاشة رئيسية طلعت
(UrTV أو شاشة التلفزيون أو معالج الإعداد)، وكم أخذ التلفزيون من التشغيل لين جهز، ونرسلها مع رقم التقرير. مرتين بس أو ثلاث أيام،
اللي يجي أول، وبعدها ما يرجع يسويها أبد. يقرأ بس، ما يغيّر شي.

## اللي ما نرسله أبد

اسم شبكة الواي فاي، أي عنوان (IP أو MAC)، الرقم التسلسلي، معرّف الجهاز أو الإعلانات، الحسابات أو الإيميل، الموقع، المنطقة الزمنية،
التطبيقات اللي برا قائمتنا، اسم الفلاشة أو ملفاتها، وأي شي تكتبه. ما فيه خانة كتابة في التقرير أصلًا.

## التحليل

يُحلَّل التقرير آليًا لدى مزوّد خدمة نستخدمه: **Anthropic** (نموذج Claude). اللي يوصله هو نوع التلفزيون ونتائج الفحص بالأرقام بس، بدون
الرقم العشوائي وبدون الوقت والمدينة. التحليل يختار من قائمة أسباب وحلول كتبناها نحن، وما يظهر لك أي كلام منه. وأحيانًا يطلب من التلفزيون
قراءة إضافية من قائمة ثابتة داخل التطبيق (مثل: نسخة تطبيق معيّن من قائمتنا، أو إعداد معيّن من قائمتنا)؛ كلها قراءة بس.

## وين تنحفظ

في جدول خاص فينا على Google، ونسخة منه في مستودع خاص على GitHub، عشان نصلّح المشاكل لكل نوع تلفزيون. ما نبيعها ولا نشاركها.

## تغيّر رأيك

من شاشة البداية: «إرسال التقرير: مشغّل/مطفي». وإذا حذفت التطبيق ينمسح الرقم العشوائي.

---

## Privacy (English)

**What it does.** It only reads and measures. It changes no setting, turns nothing on or off, installs nothing and asks for no
permission at run time. Install-time permissions are normal ones: internet, network state, Wi-Fi state (only for the signal level on
Android 9 and older), and «run at startup» (only for the check after a restart, and only when you agreed to it).

**What is sent, only after you agree.** The TV's type and Android version; our apps' versions when installed; every check's result as
machine values; a random id for this install (gone with an uninstall) so repeated reports fold together; the city only if you say yes
(off by default); the TV's load during the check (total and free memory, how busy the processor is where Android lets an app read
it, how many apps run, how long the TV has been on, whether our apps run; the 5 apps using most memory only on old Android, and any
app outside our lists only as «other»); and, when you checked this TV before installing UrTV, that earlier report's code with the
first report after, so we can compare the same TV before and after.

**The check after a restart.** Where UrTV is installed, the consent screen has one more line, «ونشيك مرتين بعد أول إعادة تشغيل», on
by default (you can turn it off there or on the privacy screen). If you leave it on and send the report: when the TV next starts, and
about 10 minutes later, the doctor looks at which home screen came up (UrTV, the TV's own, or the setup wizard) and how long the TV
took to start, and sends that with the report's code. Twice at most or three days, whichever comes first, then never again. It only
reads.

**Never sent.** The Wi-Fi name, any IP or MAC address, the serial number, device or advertising ids, accounts or email, location, time
zone, apps outside our lists, the USB drive's name or files, anything typed. The report has no free text at all.

**The analysis.** The report is analysed automatically by a service provider we use: **Anthropic** (the Claude model). It receives the
TV's type and the check results only, without the random id, the time or the city. It picks from causes and tips we wrote; none of its
words are shown to you. It may ask the TV for a few more readings from a fixed list built into the app (for example a listed app's
version or a listed setting); every one of them only reads.

**Where it is kept.** In our private Google spreadsheet and a private GitHub repository, to fix problems per TV model. Not sold or shared.

**Changing your mind.** On the start screen: «إرسال التقرير: مشغّل/مطفي». Uninstalling removes the random id.
