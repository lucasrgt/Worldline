package org.spongepowered.asm.mixin;

/** First-party stand-in for the Mixin annotation, with the same name and members. */
public @interface Mixin {
    Class<?>[] value() default {};
}
