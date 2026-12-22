package com.efactory.hub.vendor;

import com.efactory.hub.workflow.GateResult;

import java.util.UUID;

/**
 * The hard gate for placing a live job with a vendor (FR-WF-02, FR-VO-18, D-35): only an active vendor
 * may get one, and until it is an Approved Active Vendor it is a pilot vendor that may hold only a few
 * live jobs, each marked low-risk. The Order module calls this before it assigns a job.
 */
public interface VendorJobRules {

    GateResult mayTakeLiveJob(UUID vendorId, boolean lowRiskJob, int liveJobsHeld);
}
