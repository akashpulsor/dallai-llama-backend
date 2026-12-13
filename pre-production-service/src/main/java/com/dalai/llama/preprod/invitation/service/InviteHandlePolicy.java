package com.dalai.llama.preprod.invitation.service;

import org.springframework.stereotype.Component;

import java.text.Normalizer;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Pure rules for the name part of an invitation link (dalaillama.in/w/&lt;handle&gt;). Same shape as
 * the landing Worker's invite-links.js so both kinds of /w/ link read alike. Whether a valid
 * handle is still free is a database question for {@link PublishService}.
 */
@Component
public class InviteHandlePolicy {

    public static final int MIN_LENGTH = 3;
    public static final int MAX_LENGTH = 48;
    private static final Pattern VALID = Pattern.compile("^[a-z0-9]+(?:-[a-z0-9]+)*$");
    private static final Pattern NOT_ALLOWED = Pattern.compile("[^a-z0-9]+");
    private static final Pattern MARKS = Pattern.compile("\\p{M}+");
    private static final Set<String> RESERVED = Set.of(
            "publish", "admin", "api", "p", "preview", "studio", "www", "w", "login", "help",
            "support", "dalai", "dalaillama", "demo", "test", "new", "edit", "settings");

    public enum Problem { TOO_SHORT, TOO_LONG, INVALID_FORMAT, RESERVED }

    /** "Priya Sharma & Rahul" -> "priya-sharma-rahul"; accents dropped, cut to the max length. */
    public String normalize(String raw) {
        if (raw == null) return "";
        String ascii = MARKS.matcher(Normalizer.normalize(raw, Normalizer.Form.NFD)).replaceAll("");
        String slug = trimHyphens(NOT_ALLOWED.matcher(ascii.toLowerCase(Locale.ROOT)).replaceAll("-"));
        return slug.length() <= MAX_LENGTH ? slug : trimHyphens(slug.substring(0, MAX_LENGTH));
    }

    public Optional<Problem> problem(String handle) {
        if (handle == null || handle.length() < MIN_LENGTH) return Optional.of(Problem.TOO_SHORT);
        if (handle.length() > MAX_LENGTH) return Optional.of(Problem.TOO_LONG);
        if (!VALID.matcher(handle).matches()) return Optional.of(Problem.INVALID_FORMAT);
        if (RESERVED.contains(handle)) return Optional.of(Problem.RESERVED);
        return Optional.empty();
    }

    /** Candidates in the order a couple would like them: names, then + year, + city, swapped names. */
    public List<String> candidates(String brideName, String groomName, Integer year, String city) {
        Set<String> out = new LinkedHashSet<>();
        String first = firstName(brideName);
        String second = firstName(groomName);
        String base = normalize(first + " weds " + second);
        add(out, base);
        if (year != null) add(out, normalize(base + "-" + year));
        if (city != null && !city.isBlank()) add(out, normalize(base + "-" + city));
        add(out, normalize(second + " weds " + first));
        add(out, normalize(first + " " + second));
        return List.copyOf(out);
    }

    private void add(Set<String> out, String candidate) {
        if (problem(candidate).isEmpty()) out.add(candidate);
    }

    private static String firstName(String name) {
        if (name == null || name.isBlank()) return "";
        return name.trim().split("\\s+")[0];
    }

    private static String trimHyphens(String s) {
        int start = 0;
        int end = s.length();
        while (start < end && s.charAt(start) == '-') start++;
        while (end > start && s.charAt(end - 1) == '-') end--;
        return s.substring(start, end);
    }
}
