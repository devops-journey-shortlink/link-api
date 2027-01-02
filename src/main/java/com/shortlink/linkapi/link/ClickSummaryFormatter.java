package com.shortlink.linkapi.link;

import java.util.Map;
import java.util.TreeMap;

/** Turns the click count of each channel into a short text report. */
public final class ClickSummaryFormatter {

  private static final int MAX_LABEL_LENGTH = 20;

  private ClickSummaryFormatter() {
  }

  public static String format(String code, Map<String, Long> clicksByChannel) {
    StringBuilder report = new StringBuilder();
    report.append("Link ").append(code).append('\n');
    if (clicksByChannel.isEmpty()) {
      report.append("No clicks yet");
      return report.toString();
    }
    long total = 0;
    for (long clicks : clicksByChannel.values()) {
      total += clicks;
    }
    for (Map.Entry<String, Long> entry : new TreeMap<>(clicksByChannel).entrySet()) {
      report.append(shorten(entry.getKey()));
      report.append(": ");
      report.append(entry.getValue());
      report.append(" (");
      report.append(percent(entry.getValue(), total));
      report.append("%)\n");
    }
    report.append("Total: ").append(total);
    return report.toString();
  }

  private static String shorten(String label) {
    if (label.length() <= MAX_LABEL_LENGTH) {
      return label;
    }
    return label.substring(0, MAX_LABEL_LENGTH) + "...";
  }

  private static long percent(long part, long total) {
    if (total == 0) {
      return 0;
    }
    return Math.round(part * 100.0 / total);
  }
}
