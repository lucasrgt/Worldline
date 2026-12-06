import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;

/** First-party loader stand-in for ModLoader's config property annotation. */
@Retention(RetentionPolicy.RUNTIME)
public @interface MLProp {
    String name() default "";

    double min() default Double.NEGATIVE_INFINITY;

    double max() default Double.POSITIVE_INFINITY;
}
