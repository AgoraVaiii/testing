package com.clinic.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.jayway.jsonpath.JsonPath;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

class GuestBookingIntegrationTests extends IntegrationTestSupport {
  @Test
  void identicalGuestNamesCreateIndependentPatients() throws Exception {
    MvcResult first = submitGuest("Myra Abaila", false, null);
    MvcResult second = submitGuest("Myra Abaila", false, null);

    assertThat(first.getResponse().getStatus()).isEqualTo(201);
    assertThat(second.getResponse().getStatus()).isEqualTo(201);

    String firstPatientId = JsonPath.read(body(first), "$.patientId");
    String secondPatientId = JsonPath.read(body(second), "$.patientId");
    String firstGuestId = JsonPath.read(body(first), "$.patientIdentifier");
    String secondGuestId = JsonPath.read(body(second), "$.patientIdentifier");

    assertThat(firstPatientId).isNotEqualTo(secondPatientId);
    assertThat(firstGuestId).startsWith("GST-").isNotEqualTo(secondGuestId);
  }

  @Test
  void returningGuestReusesPatientUuidAndRejectsInvalidIdentity() throws Exception {
    MvcResult first = submitGuest("Myra Abaila", false, null);
    assertThat(first.getResponse().getStatus()).isEqualTo(201);
    String originalPatientId = JsonPath.read(body(first), "$.patientId");
    String guestIdentifier = JsonPath.read(body(first), "$.patientIdentifier");

    MvcResult returning = submitGuest("Myra Abaila", true, guestIdentifier);
    assertThat(returning.getResponse().getStatus()).isEqualTo(201);
    assertThat((String) JsonPath.read(body(returning), "$.patientId")).isEqualTo(originalPatientId);

    MvcResult invalid = submitGuest("Myra Abaila", true, "GST-NOTREAL");
    assertThat(invalid.getResponse().getStatus()).isEqualTo(400);
  }

  @Test
  void guestIdentifierIsAvailableAfterClinicianRoutesTheVisit() throws Exception {
    String clinician = readyToken(adminToken(), "CLINICIAN");
    MvcResult booking = submitGuest("Referral Guest", false, null);
    String guestIdentifier = JsonPath.read(body(booking), "$.patientIdentifier");
    String requestId =
        JsonPath.read(body(getWithToken("/api/demo/state", clinician)), "$.requests[0].id");

    MvcResult accepted =
        mvc.perform(
                withToken(
                    post("/api/demo/clinic-requests/" + requestId + "/accept")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"),
                    clinician))
            .andReturn();
    assertThat(accepted.getResponse().getStatus()).isEqualTo(200);

    MvcResult intake =
        mvc.perform(
                withToken(
                    post("/api/demo/clinic-requests/" + requestId + "/complete-intake")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                            json(
                                "bp",
                                "120/80",
                                "temperature",
                                "36.5",
                                "height",
                                "170",
                                "weight",
                                "65",
                                "pr",
                                "72",
                                "rr",
                                "18",
                                "purpose",
                                "Consultation",
                                "remarks",
                                "")),
                    clinician))
            .andReturn();
    assertThat(intake.getResponse().getStatus()).isEqualTo(200);

    String routedVisit = body(getWithToken("/api/demo/state", clinician));
    assertThat((String) JsonPath.read(routedVisit, "$.consultations[0].identifier"))
        .isEqualTo(guestIdentifier);
    assertThat((String) JsonPath.read(routedVisit, "$.consultations[0].studentId"))
        .isEqualTo(guestIdentifier);
    assertThat((String) JsonPath.read(routedVisit, "$.consultations[0].visitorType"))
        .isEqualTo("Guest");
  }

  @Test
  void referralCodeIsNotUsedAsPatientIdWhenGuestIdentifierIsMissing() throws Exception {
    String clinician = readyToken(adminToken(), "CLINICIAN");
    MvcResult booking = submitGuest("Missing Identifier Guest", false, null);
    String patientId = JsonPath.read(body(booking), "$.patientId");
    jdbc.update("UPDATE patients SET identifier = NULL WHERE id = ?", UUID.fromString(patientId));

    MvcResult queue = getWithToken("/api/demo/clinic-requests", clinician);
    assertThat(queue.getResponse().getStatus()).isEqualTo(200);
    String referralCode = JsonPath.read(body(queue), "$.requests[0].externalRequestId");
    String displayedPatientId = JsonPath.read(body(queue), "$.requests[0].studentId");

    assertThat(referralCode).startsWith("CLN-");
    assertThat(displayedPatientId).isEmpty();
  }

  private MvcResult submitGuest(String name, boolean returning, String guestIdentifier)
      throws Exception {
    String payload =
        """
        {
          "visitorType":"GUEST",
          "name":"%s",
          "guestIdentifier":"%s",
          "guestRelation":"Family Relative",
          "hasVisitedClinic":%s,
          "emergencyName":"Emergency Contact",
          "emergencyRelation":"Parent / Guardian",
          "emergencyMobile":"09123456789",
          "serviceType":"Medical consultation",
          "concern":"Test concern",
          "details":"Test details",
          "healthAnswers":{"diagnosis1":"No"}%s
        }
        """
            .formatted(
                name,
                guestIdentifier == null ? "" : guestIdentifier,
                returning,
                returning
                    ? ""
                    : """
                  ,"firstVisitProfile":{
                    "address":"Test Address",
                    "birthdate":"2000-01-01",
                    "age":"26",
                    "status":"Single",
                    "sex":"Female",
                    "bloodType":"O",
                    "immunization":"None"
                  }
                  """);
    return mvc.perform(
            post("/api/demo/requests").contentType(MediaType.APPLICATION_JSON).content(payload))
        .andReturn();
  }
}
