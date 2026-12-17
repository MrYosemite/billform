package gr.energy.billform.persistence;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.repository.Repository;

/** The queries the adapter needs; each is served by an index of the submission table. */
interface SubmissionRows extends Repository<SubmissionRow, UUID> {

    List<SubmissionRow> findAllByOrderByCreatedAtDesc();

    List<SubmissionRow> findBySupplyNumberNormalizedOrderByCreatedAtDesc(String supplyNumberNormalized);

    List<SubmissionRow> findBySupplyNumberNormalizedInOrderByCreatedAtDesc(Collection<String> supplyNumbersNormalized);
}
