package com.efactory.hub.customer.internal;

import com.efactory.hub.customer.CustomerDirectory;
import com.efactory.hub.shared.text.SearchTerms;
import com.efactory.hub.workflow.GateResult;
import com.efactory.hub.workflow.WorkflowEngine;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * {@link CustomerDirectory} for other modules. Gates of other modules call it, and the workflow engine needs every
 * gate, so the engine is looked up when first used rather than injected.
 */
@Service
class CustomerDirectoryService implements CustomerDirectory {

    private final CustomerRepository customers;
    private final CustomerContactRepository contacts;
    private final AccountRules rules;
    private final ObjectProvider<WorkflowEngine> workflow;

    CustomerDirectoryService(CustomerRepository customers, CustomerContactRepository contacts, AccountRules rules,
            ObjectProvider<WorkflowEngine> workflow) {
        this.customers = customers;
        this.contacts = contacts;
        this.rules = rules;
        this.workflow = workflow;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<CustomerCard> find(UUID customerId) {
        return customerId == null ? Optional.empty() : customers.findById(customerId).map(this::card);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<CustomerCard> match(String gstin, String email) {
        if (gstin != null && !gstin.isBlank()) {
            Optional<Customer> byGstin = customers.findFirstByGstinIgnoreCase(gstin.trim());
            if (byGstin.isPresent()) {
                return byGstin.map(this::card);
            }
        }
        if (email != null && !email.isBlank()) {
            return contacts.findByEmailIgnoreCase(email.trim().toLowerCase(Locale.ROOT)).stream()
                    .findFirst()
                    .flatMap(contact -> customers.findById(contact.getCustomerId()))
                    .map(this::card);
        }
        return Optional.empty();
    }

    @Override
    @Transactional(readOnly = true)
    public List<CustomerCard> search(String text) {
        SearchTerms terms = SearchTerms.of(text);
        if (terms == null) {
            return List.of();
        }
        return customers.search(null, terms.like(), terms.digits()).stream().limit(20).map(this::card).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public GateResult rfqAccess(UUID customerId) {
        return rules.rfqAccess(customerId == null ? null : customers.findById(customerId).orElse(null));
    }

    private CustomerCard card(Customer customer) {
        CustomerContact primary = contacts.findByCustomerIdOrderByPrimaryDescNameAsc(customer.getId()).stream()
                .findFirst().orElse(null);
        return new CustomerCard(customer.getId(), customer.getCompanyName(), customer.getLeadNumber(),
                customer.getCustomerNumber(), customer.getGstin(), customer.getLocation(), customer.getStatus().name(),
                workflow.getObject().statusName(KycService.WORKFLOW, customer.getStatus().name()),
                primary == null ? null : primary.getName(), primary == null ? null : primary.getEmail(),
                primary == null ? null : primary.getMobile(), customer.getRmUserId());
    }
}
