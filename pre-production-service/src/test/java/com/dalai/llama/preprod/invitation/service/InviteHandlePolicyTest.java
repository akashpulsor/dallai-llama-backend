package com.dalai.llama.preprod.invitation.service;

import com.dalai.llama.preprod.invitation.service.InviteHandlePolicy;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** The link a couple shares is built from their names and must be safe in a URL. */
class InviteHandlePolicyTest {

    private final InviteHandlePolicy policy = new InviteHandlePolicy();

    @Test
    void normalizesNamesIntoAUrlSafeHandle() {
        assertThat(policy.normalize("  Priyá  & Rahul!! ")).isEqualTo("priya-rahul");
        assertThat(policy.normalize("A".repeat(80))).hasSize(InviteHandlePolicy.MAX_LENGTH);
    }

    @Test
    void rejectsReservedShortAndMalformedHandles() {
        assertThat(policy.problem("publish")).contains(InviteHandlePolicy.Problem.RESERVED);
        assertThat(policy.problem("ab")).contains(InviteHandlePolicy.Problem.TOO_SHORT);
        assertThat(policy.problem("priya--rahul")).contains(InviteHandlePolicy.Problem.INVALID_FORMAT);
        assertThat(policy.problem("priya-weds-rahul")).isEmpty();
    }

    @Test
    void suggestsNamesThenYearThenCityThenSwapped() {
        assertThat(policy.candidates("Priya Sharma", "Rahul Verma", 2027, "Jaipur"))
                .containsExactly("priya-weds-rahul", "priya-weds-rahul-2027", "priya-weds-rahul-jaipur",
                        "rahul-weds-priya", "priya-rahul");
    }
}
