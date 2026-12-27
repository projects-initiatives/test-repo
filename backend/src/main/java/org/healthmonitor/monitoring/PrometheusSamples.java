package org.healthmonitor.monitoring;

import org.healthmonitor.model.enums.ErrorType;
import java.util.HashSet;
import java.util.regex.Pattern;

/** Prometheus text format, exact sample name and exactly one series. */
final class PrometheusSamples {
    private static final String NAME = "[A-Za-z_:][A-Za-z0-9_:]*";
    private static final String LABEL = "[A-Za-z_][A-Za-z0-9_]*\\s*=\\s*\"(?:[^\"\\\\]|\\\\[n\"\\\\])*+\"";
    private static final Pattern SAMPLE = Pattern.compile("^(" + NAME + ")(?:\\{\\s*((?:" + LABEL + "(?:\\s*,\\s*" + LABEL + ")*+\\s*,?)?)\\s*})?[ \\t]+([^ \\t]+)(?:[ \\t]+-?[0-9]+)?[ \\t]*$");
    private static final Pattern LABEL_PATTERN = Pattern.compile("([A-Za-z_][A-Za-z0-9_]*)" + LABEL.substring("[A-Za-z_][A-Za-z0-9_]*".length()));
    private static final Pattern NUMBER = Pattern.compile("[+-]?(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)(?:[eE][+-]?[0-9]+)?");
    private static final Pattern PREFIX = Pattern.compile("^(" + NAME + ")(?=\\{|\\s|$)");
    static final class SampleException extends Exception {
        final ErrorType type;
        SampleException(ErrorType type) { super(type.name()); this.type = type; }
    }
    private PrometheusSamples() {}
    static double read(String body, String name) throws SampleException {
        double result = 0;
        int count = 0;
        var lines = body.lines().iterator();
        while (lines.hasNext()) {
            String text = lines.next().strip();
            if (text.isEmpty() || text.startsWith("#")) continue;
            var prefix = PREFIX.matcher(text);
            if (!prefix.find() || !prefix.group(1).equals(name)) continue;
            var sample = SAMPLE.matcher(text);
            if (!sample.matches() || !NUMBER.matcher(sample.group(3)).matches()) throw new SampleException(ErrorType.INVALID_RESPONSE);
            if (sample.group(2) != null) {
                var labels = LABEL_PATTERN.matcher(sample.group(2));
                var seen = new HashSet<String>();
                while (labels.find()) if (!seen.add(labels.group(1))) throw new SampleException(ErrorType.INVALID_RESPONSE);
            }
            try { result = Double.parseDouble(sample.group(3)); }
            catch (NumberFormatException e) { throw new SampleException(ErrorType.INVALID_RESPONSE); }
            if (!Double.isFinite(result)) throw new SampleException(ErrorType.INVALID_RESPONSE);
            count++;
        }
        if (count == 0) throw new SampleException(ErrorType.METRIC_NOT_FOUND);
        if (count > 1) throw new SampleException(ErrorType.AMBIGUOUS_METRIC);
        return result;
    }
}
