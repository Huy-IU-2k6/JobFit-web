package com.jobfit.resume;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Keeps only the parts of a job description that describe the job itself.
 *
 * <p>Imported postings usually end with a company profile ("Company Description", "About Grab"),
 * a benefits list and legal notes. Those sections mention what the employer does in general, so
 * a Bosch posting for an SAP intern says the company "develops embedded systems" and the job was
 * tagged with Embedded Systems. Skill detection on a job description should read the duties and
 * requirements only.</p>
 *
 * <p>The text is split at heading lines. A heading that names a company, culture or benefits
 * section starts a skipped part; a heading that names duties, requirements or skills ends it.
 * Lines that are not recognised headings keep the current state, so bullet items inside a
 * benefits list stay skipped.</p>
 */
public final class JobDescriptionFilter {

    private static final int MAX_HEADING_LENGTH = 70;

    private static final Pattern JOB_HEADING = Pattern.compile(
            "^(job description|job summary|the role|role( purpose| overview| description)?|position summary"
                    + "|about (the|this) (role|job|opportunity|position|team)"
                    + "|(key |main |your )?(responsibilities|duties|tasks)"
                    + "|(basic |minimum |required |preferred |additional )?(qualifications|requirements|skills( required)?)"
                    + "|what (you('|’)ll|you will) (do|work on)|what you (bring|need|have|will need)|who you are"
                    + "|your (impact|day-to-day|mission|role)|nice[- ]to[- ]have|preferred|must[- ]have"
                    + "|technical skills|experience|tech stack|you have|you are)\\b.*$",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern COMPANY_HEADING = Pattern.compile(
            "^(company (description|overview|profile)|about (us|the company)|who we are"
                    + "|our (company|mission|story|culture|values|team)|why (join|work)|join (us|our|[a-z]+ and)"
                    + "|life at|working at|benefits?|what we offer|perks|compensation( and benefits)?"
                    + "|additional information|equal (employment )?opportunit|diversity|privacy)\\b.*$",
            Pattern.CASE_INSENSITIVE);

    /** "About Grab and Our Workplace", "About Bosch": an "About" heading that is not about the role. */
    private static final Pattern ABOUT_OTHER = Pattern.compile("^about\\s+\\S.*$", Pattern.CASE_INSENSITIVE);

    private JobDescriptionFilter() {
    }

    /**
     * Returns the job-specific part of {@code description}. If nothing would remain, the original
     * text is returned so that a posting without recognisable headings is still scanned.
     */
    public static String jobSpecificText(String description) {
        if (description == null || description.isBlank()) {
            return description;
        }
        List<String> kept = new ArrayList<>();
        boolean skipping = false;
        for (String line : description.split("\\R")) {
            String heading = headingText(line);
            if (heading != null) {
                if (JOB_HEADING.matcher(heading).matches()) {
                    skipping = false;
                } else if (COMPANY_HEADING.matcher(heading).matches() || ABOUT_OTHER.matcher(heading).matches()) {
                    skipping = true;
                    continue;
                }
            }
            if (!skipping) {
                kept.add(line);
            }
        }
        String result = String.join("\n", kept);
        return result.isBlank() ? description : result;
    }

    /** The line without markdown markers and a trailing colon, or null if it cannot be a heading. */
    static String headingText(String line) {
        String text = line.strip()
                .replaceFirst("^#{1,6}\\s*", "")
                .replaceAll("^\\*\\*(.*)\\*\\*$", "$1")
                .strip();
        if (text.endsWith(":")) {
            text = text.substring(0, text.length() - 1).strip();
        }
        if (text.isEmpty() || text.length() > MAX_HEADING_LENGTH) {
            return null;
        }
        char last = text.charAt(text.length() - 1);
        if (last == '.' || last == ',' || last == ';') {
            return null;
        }
        return text.toLowerCase(Locale.ROOT).equals(text) && text.split("\\s+").length > 6 ? null : text;
    }
}
