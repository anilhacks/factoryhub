package com.efactory.hub.production.internal;

import com.efactory.hub.production.internal.ProductionViews.ClientTracking;
import com.efactory.hub.production.internal.ProductionViews.CorrectionInput;
import com.efactory.hub.production.internal.ProductionViews.PlanInput;
import com.efactory.hub.production.internal.ProductionViews.PoProduction;
import com.efactory.hub.production.internal.ProductionViews.StageDue;
import com.efactory.hub.production.internal.ProductionViews.StageSetting;
import com.efactory.hub.production.internal.ProductionViews.StageUpdateInput;
import com.efactory.hub.production.internal.ProductionViews.VendorProduction;
import com.efactory.hub.production.internal.ProductionViews.VendorStageDue;
import org.springframework.web.bind.annotation.RequestParam;
import com.efactory.hub.shared.web.ApiPaths;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/** Production tracking (EP-21, D-61): vendor stage updates, Operations' plan and corrections, client tracking. */
@RestController
@Tag(name = "Production")
class ProductionController {

    private static final String STAFF = ApiPaths.V1 + "/orders/{orderId}/production";

    private final ProductionService production;

    ProductionController(ProductionService production) {
        this.production = production;
    }

    @Operation(operationId = "listProductionStages", summary = "Production stages, in order, from configuration "
            + "(staff)")
    @GetMapping(ApiPaths.V1 + "/settings/production-stages")
    List<StageSetting> stages() {
        return production.settings();
    }

    @Operation(operationId = "getVendorPoProduction", summary = "Stages of one of the own purchase orders (vendor)")
    @GetMapping(ApiPaths.V1 + "/vendor-pos/{poNumber}/production")
    VendorProduction vendorView(@PathVariable String poNumber) {
        return production.vendorView(poNumber);
    }

    @Operation(operationId = "reportProductionStage", summary = "Report the next stage, with an optional note and "
            + "photo (vendor, po:respond)")
    @PostMapping(ApiPaths.V1 + "/vendor-pos/{poNumber}/production")
    VendorProduction report(@PathVariable String poNumber, @Valid @RequestBody StageUpdateInput input) {
        return production.report(poNumber, input);
    }

    @Operation(operationId = "getOrderProduction", summary = "Planned and actual stages of each vendor PO of an "
            + "order (staff, order:view)")
    @GetMapping(STAFF)
    List<PoProduction> orderView(@PathVariable UUID orderId) {
        return production.orderView(orderId);
    }

    @Operation(operationId = "replanProduction", summary = "Change a vendor PO's planned stage dates (staff, "
            + "order:operate)")
    @PutMapping(STAFF + "/{vendorPoId}/plan")
    List<PoProduction> replan(@PathVariable UUID orderId, @PathVariable UUID vendorPoId,
            @Valid @RequestBody PlanInput input) {
        return production.replan(orderId, vendorPoId, input);
    }

    @Operation(operationId = "correctProductionStage", summary = "Set the stage a vendor PO is really at, with a "
            + "reason (staff, order:operate)")
    @PostMapping(STAFF + "/{vendorPoId}/correct")
    List<PoProduction> correct(@PathVariable UUID orderId, @PathVariable UUID vendorPoId,
            @Valid @RequestBody CorrectionInput input) {
        return production.correct(orderId, vendorPoId, input);
    }

    @Operation(operationId = "listVendorStagesDue", summary = "The next stage of each own acknowledged PO, due "
            + "within the given days or late (vendor dashboard)")
    @GetMapping(ApiPaths.V1 + "/vendor-production/due")
    List<VendorStageDue> vendorDue(@RequestParam(defaultValue = "7") int days) {
        return production.vendorDue(days);
    }

    @Operation(operationId = "listStagesDue", summary = "The next stage of every open vendor PO, due within the "
            + "given days or late (staff, order:view)")
    @GetMapping(ApiPaths.V1 + "/production/due")
    List<StageDue> staffDue(@RequestParam(defaultValue = "7") int days) {
        return production.staffDue(days);
    }

    @Operation(operationId = "getMyOrderTracking", summary = "The own order's production stages (customer)")
    @GetMapping(ApiPaths.V1 + "/my-orders/{orderId}/tracking")
    ClientTracking clientView(@PathVariable UUID orderId) {
        return production.clientView(orderId);
    }
}
