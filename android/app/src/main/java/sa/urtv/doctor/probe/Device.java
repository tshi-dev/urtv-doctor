package sa.urtv.doctor.probe;

import java.util.List;
import java.util.Map;

/**
 * Everything a probe may ask of the TV. Every method only reads or measures: there is no way through this interface to write a
 * setting, turn a package on or off, install, open an account screen or read personal data. ProbeSafetyTest checks that every
 * method here is a read (by its name), and scans the Android side (sa.urtv.doctor.AndroidDevice) for any writing API.
 * Arguments are already checked against the allow-lists before a method is called; the Android side checks them again.
 */
public interface Device {
    /** runs one automatic check again, with more detail: {verdict, why, raw} */
    Map<String, Object> readCheck(String checkId);

    /** one listed package: {installed, enabled_setting, app_enabled, version, build, system} */
    Map<String, Object> readPackage(String pkg);

    /** the packages that answer a named intent, the default first (null first entry when the chooser would answer) */
    List<String> resolveIntent(String intentName);

    /** one Settings value as text, or null when unreadable on this TV */
    String readSetting(String namespace, String key);

    /** asks the person for one key and measures it: {pressed, latency_ms} */
    Map<String, Object> timeKey(String key, long timeoutMs);

    /** starts one of our own apps by its launch intent and measures the time to its first frame covering ours: {ms, started} */
    Map<String, Object> timeStart(String pkg);

    /** DNS time and an HTTPS HEAD of one listed host: {ok, dns_ms, ms, http, fail} */
    Map<String, Object> headHost(String host);
}
