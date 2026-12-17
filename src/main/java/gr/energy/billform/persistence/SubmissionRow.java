package gr.energy.billform.persistence;

import java.time.Instant;
import java.util.UUID;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

/** One row of the submission table, as Spring Data JDBC maps it. Only the adapter sees it. */
@Table("SUBMISSION")
record SubmissionRow(
        @Id UUID id,
        Instant createdAt,
        String submittedBy,
        String fullName,
        String streetAddress,
        String postalCode,
        String cityArea,
        String supplyNumber,
        String supplyNumberNormalized,
        String extractedFullName,
        String extractedStreetAddress,
        String extractedPostalCode,
        String extractedCityArea,
        String extractedSupplyNumber,
        String correctedFields,
        boolean confirmedDuplicate,
        UUID confirmedDuplicateOf) {
}
