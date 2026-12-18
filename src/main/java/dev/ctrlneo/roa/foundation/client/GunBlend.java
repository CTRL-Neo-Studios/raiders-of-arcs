package dev.ctrlneo.roa.foundation.client;

import dev.ctrlneo.ctrlmotion.api.MotionDiagnostics;
import dev.ctrlneo.ctrlmotion.api.RigProfile;

import java.util.List;
import java.util.Locale;

/** Per-playback resolved settings. Diagnostics read the same values used for sampling. */
public final class GunBlend {
    private final String role, fallbackName;
    private final RigProfile.Curve defaultCurve;
    private final double minimum;
    private RigProfile.Transition authored;
    private double fallback, scale;
    private RigProfile.ResolvedTransition enter, exit;

    public GunBlend(String role, String fallbackName, RigProfile.Curve defaultCurve, double minimum) {
        this.role = role;
        this.fallbackName = fallbackName;
        this.defaultCurve = defaultCurve;
        this.minimum = minimum;
    }

    public void configure(RigProfile.Transition authored, double fallback, double scale) {
        if (this.authored == authored && this.fallback == fallback && this.scale == scale) return;
        this.authored = authored;
        this.fallback = fallback;
        this.scale = scale;
        enter = authored.resolve(true, fallback, defaultCurve);
        exit = authored.resolve(false, fallback, defaultCurve);
    }

    private RigProfile.ResolvedTransition side(boolean entering) {
        return entering ? enter : exit;
    }

    public double seconds(boolean entering) {
        return Math.max(minimum, side(entering).seconds() * scale);
    }

    public RigProfile.Curve curve(boolean entering) {
        return side(entering).curve();
    }

    private String source(RigProfile.Source source, boolean entering, String host) {
        return switch (source) {
            case HOST -> host;
            case ROLE -> role;
            case DIRECTION -> role + (entering ? ".enter" : ".exit");
        };
    }

    public void inspect(List<MotionDiagnostics.Blend> out) {
        if (authored == null) return;
        out.add(describe(true));
        out.add(describe(false));
    }

    private MotionDiagnostics.Blend describe(boolean entering) {
        var value = side(entering);
        String duration = source(value.secondsSource(), entering, fallbackName);
        if (scale != 1) duration += String.format(Locale.ROOT, " ×%.3g", scale);
        if (value.seconds() * scale < minimum) duration += " (min)";
        return new MotionDiagnostics.Blend(role, entering, seconds(entering), value.curve(), duration,
                source(value.curveSource(), entering, "default"));
    }
}
