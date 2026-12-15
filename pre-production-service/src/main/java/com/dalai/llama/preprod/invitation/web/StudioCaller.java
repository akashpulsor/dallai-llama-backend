package com.dalai.llama.preprod.invitation.web;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** On a {@code UUID} parameter of a studio endpoint: the id of the studio account making the call,
 * resolved by {@link StudioCallerResolver} from whichever way that path signs callers in. */
@Target(ElementType.PARAMETER)
@Retention(RetentionPolicy.RUNTIME)
public @interface StudioCaller {
}
