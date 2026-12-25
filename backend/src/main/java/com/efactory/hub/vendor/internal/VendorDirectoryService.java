package com.efactory.hub.vendor.internal;

import com.efactory.hub.vendor.VendorDirectory;
import com.efactory.hub.workflow.WorkflowEngine;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Vendors for RFQ shortlists (ST-17.1). */
@Service
class VendorDirectoryService implements VendorDirectory {

    private final VendorRepository vendors;
    private final MachineRepository machines;
    private final TierRepository tiers;
    private final SkillTagRepository skills;
    private final JdbcTemplate jdbc;
    private final RateCardRepository rateCards;
    private final WorkflowEngine workflow;

    VendorDirectoryService(VendorRepository vendors, MachineRepository machines, TierRepository tiers,
            SkillTagRepository skills, JdbcTemplate jdbc, WorkflowEngine workflow, RateCardRepository rateCards) {
        this.rateCards = rateCards;
        this.vendors = vendors;
        this.machines = machines;
        this.tiers = tiers;
        this.skills = skills;
        this.jdbc = jdbc;
        this.workflow = workflow;
    }

    @Override
    @Transactional(readOnly = true)
    public List<VendorCandidate> eligibleForRfqs() {
        Map<UUID, List<String[]>> skills = skills();
        return vendors.findByStatusIn(VendorGates.APPROVED_FOR_JOBS).stream()
                .map(vendor -> card(vendor, skills.getOrDefault(vendor.getId(), List.of())))
                .sorted(Comparator.comparing(VendorCandidate::companyName, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<VendorCandidate> candidate(UUID vendorId) {
        return vendors.findById(vendorId).map(vendor -> card(vendor, skills().getOrDefault(vendorId, List.of())));
    }

    @Override
    @Transactional(readOnly = true)
    public List<SkillChoice> skillTags() {
        return skills.findAllByOrderBySortOrderAscNameAsc().stream().filter(SkillTag::isActive)
                .map(skill -> new SkillChoice(skill.getCode(), skill.getName())).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public boolean mayReceiveRfqs(UUID vendorId) {
        return vendors.findById(vendorId).map(vendor -> VendorGates.APPROVED_FOR_JOBS.contains(vendor.getStatus()))
                .orElse(false);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public Optional<PaymentTerms> paymentTerms(UUID vendorId) {
        return rateCards.findByVendorId(vendorId)
                .filter(card -> card.getPaymentTermsDays() != null || card.getPaymentTermsNote() != null)
                .map(card -> new PaymentTerms(card.getPaymentTermsDays(), card.getPaymentTermsNote()));
    }

    private VendorCandidate card(Vendor vendor, List<String[]> skills) {
        List<VerifiedMachine> verified = machines.findByVendorIdOrderByCreatedAt(vendor.getId()).stream()
                .filter(Machine::isAuditVerified)
                .map(machine -> new VerifiedMachine(machine.getMachineType(), machine.getMake(), machine.getModel(),
                        machine.getQuantity(), machine.getBedSize(), machine.getVerifiedPrecision() != null
                                ? machine.getVerifiedPrecision() : machine.getPrecisionNote()))
                .toList();
        String tierName = vendor.getTierId() == null ? null
                : tiers.findById(vendor.getTierId()).map(Tier::getName).orElse(null);
        return new VendorCandidate(vendor.getId(), vendor.getVendorNumber(), vendor.getCompanyName(),
                vendor.getFactoryCity(), vendor.getFactoryState(), vendor.getStatus().name(),
                workflow.statusName(VendorApplicationService.WORKFLOW, vendor.getStatus().name()),
                VendorGates.APPROVED_FOR_JOBS.contains(vendor.getStatus()), tierName,
                skills.stream().map(skill -> skill[0]).toList(), skills.stream().map(skill -> skill[1]).toList(),
                verified);
    }

    /** Skill codes and names of every vendor, by vendor, in the masters' order. */
    private Map<UUID, List<String[]>> skills() {
        Map<UUID, List<String[]>> byVendor = new LinkedHashMap<>();
        jdbc.query("""
                select vs.vendor_id, st.code, st.name from vendor.vendor_skill vs
                join vendor.skill_tag st on st.id = vs.skill_tag_id
                order by st.sort_order, st.name""", row -> {
            byVendor.computeIfAbsent(row.getObject(1, UUID.class), id -> new ArrayList<>())
                    .add(new String[] {row.getString(2), row.getString(3)});
        });
        return byVendor;
    }
}
