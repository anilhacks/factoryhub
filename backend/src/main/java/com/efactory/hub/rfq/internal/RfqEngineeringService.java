package com.efactory.hub.rfq.internal;

import com.efactory.hub.documents.DrawingPages;
import com.efactory.hub.documents.FileContents;
import com.efactory.hub.documents.FileInfo;
import com.efactory.hub.documents.Files;
import com.efactory.hub.iam.Caller;
import com.efactory.hub.iam.Permissions;
import com.efactory.hub.iam.UserDirectory;
import com.efactory.hub.reporting.AuditTrail;
import com.efactory.hub.rfq.internal.RfqInputs.PartReviewInput;
import com.efactory.hub.rfq.internal.RfqInputs.QueryInput;
import com.efactory.hub.rfq.internal.RfqInputs.QueryMessageInput;
import com.efactory.hub.rfq.internal.RfqInputs.RfqMarkupAreaInput;
import com.efactory.hub.rfq.internal.RfqInputs.RfqMarkupInput;
import com.efactory.hub.rfq.internal.RfqViews.RfqDetail;
import com.efactory.hub.rfq.internal.RfqViews.RfqMarkup;
import com.efactory.hub.rfq.internal.RfqViews.RfqMarkupArea;
import com.efactory.hub.rfq.internal.RfqViews.RfqPageSize;
import com.efactory.hub.rfq.internal.RfqViews.RfqPerson;
import com.efactory.hub.rfq.internal.RfqViews.RfqQueries;
import com.efactory.hub.rfq.internal.RfqViews.RfqQueryMessageView;
import com.efactory.hub.rfq.internal.RfqViews.RfqQueryMetrics;
import com.efactory.hub.rfq.internal.RfqViews.RfqQueryView;
import com.efactory.hub.rfq.internal.RfqViews.RfqSkillChoice;
import com.efactory.hub.shared.web.BusinessException;
import com.efactory.hub.vendor.VendorDirectory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Engineering review and queries (EP-16): the engineer's review of each part (ST-16.1), query threads between
 * factoryHub and the customer with mark-ups on the drawings (ST-16.2), and their counts and response times
 * (ST-16.3). Vendors never take part in queries (D-46). Every change is audit-logged.
 */
@Service
class RfqEngineeringService {

    /** An open thread waiting longer than this for a reply is overdue (D-46). */
    static final Duration QUERY_SLA = Duration.ofDays(2);

    private final RfqRules rules;
    private final RfqPresenter presenter;
    private final RfqTransitions transitions;
    private final RfqNotices notices;
    private final PartRepository parts;
    private final PartReviewRepository reviews;
    private final RfqQueryRepository queries;
    private final RfqQueryMessageRepository messages;
    private final Files files;
    private final FileContents contents;
    private final DrawingPages pageImages;
    private final VendorDirectory vendors;
    private final UserDirectory users;
    private final AuditTrail audit;

    RfqEngineeringService(RfqRules rules, RfqPresenter presenter, RfqTransitions transitions, RfqNotices notices,
            PartRepository parts, PartReviewRepository reviews, RfqQueryRepository queries,
            RfqQueryMessageRepository messages, Files files, FileContents contents, DrawingPages pageImages,
            VendorDirectory vendors, UserDirectory users, AuditTrail audit) {
        this.rules = rules;
        this.presenter = presenter;
        this.transitions = transitions;
        this.notices = notices;
        this.parts = parts;
        this.reviews = reviews;
        this.queries = queries;
        this.messages = messages;
        this.files = files;
        this.contents = contents;
        this.pageImages = pageImages;
        this.vendors = vendors;
        this.users = users;
        this.audit = audit;
    }

    // ---- Part review (ST-16.1) ------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public List<RfqSkillChoice> skillTags() {
        RfqRules.requireStaff(Permissions.RFQ_VIEW);
        return vendors.skillTags().stream().map(skill -> new RfqSkillChoice(skill.code(), skill.name())).toList();
    }

    @Transactional
    public RfqDetail review(UUID rfqId, UUID partId, PartReviewInput input) {
        Rfq rfq = rules.visible(rfqId);
        RfqRules.requireStaff(Permissions.RFQ_ENGINEER);
        if (!RfqStatus.REVIEWABLE.contains(rfq.getStatus())) {
            throw new BusinessException("RFQ_NOT_IN_REVIEW", HttpStatus.CONFLICT,
                    "Parts are reviewed while the RFQ is in back office review");
        }
        Part part = parts.findByIdAndRfqId(partId, rfqId).filter(found -> !found.isRemoved())
                .orElseThrow(() -> new BusinessException("PART_NOT_FOUND", HttpStatus.NOT_FOUND, "Part not found"));
        PartReview.Feasibility feasibility;
        try {
            feasibility = PartReview.Feasibility.valueOf(input.feasibility().trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            throw new BusinessException("FEASIBILITY_UNKNOWN", HttpStatus.BAD_REQUEST,
                    "Feasibility is FEASIBLE, FEASIBLE_WITH_CHANGES or NOT_FEASIBLE");
        }
        Set<String> known = vendors.skillTags().stream().map(VendorDirectory.SkillChoice::code)
                .collect(Collectors.toSet());
        Set<String> skills = new LinkedHashSet<>();
        for (String code : input.requiredSkills()) {
            String upper = code.trim().toUpperCase(Locale.ROOT);
            if (!known.contains(upper)) {
                throw new BusinessException("SKILL_UNKNOWN", HttpStatus.BAD_REQUEST, "Unknown skill: " + code);
            }
            skills.add(upper);
        }
        PartReview review = reviews.findByPartId(partId).orElseGet(() -> new PartReview(partId));
        Map<String, Object> before = review.getVersion() == null ? null : review.auditView();
        review.record(part.getCurrentRevision(), feasibility, RfqService.clean(input.dfmNotes()),
                List.copyOf(skills), RfqService.clean(input.vendorDescription()));
        reviews.save(review);
        audit.record("RFQ_PART_REVIEWED", "rfq", rfq.getId(), rfq.getCustomerId(), before, review.auditView());
        return presenter.detail(rfq);
    }

    // ---- Queries (ST-16.2) ----------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public RfqQueries queries(UUID rfqId) {
        Rfq rfq = rules.visible(rfqId);
        return view(rfq);
    }

    @Transactional
    public RfqQueries raise(UUID rfqId, QueryInput input) {
        Rfq rfq = rules.visible(rfqId);
        RfqQuery.Side side = requireQuerySide();
        requireReviewable(rfq);
        UUID partId = input.partId();
        if (partId != null && parts.findByIdAndRfqId(partId, rfqId).filter(part -> !part.isRemoved()).isEmpty()) {
            throw new BusinessException("PART_NOT_FOUND", HttpStatus.NOT_FOUND, "Part not found");
        }
        Instant now = Instant.now();
        RfqQuery query = queries.save(new RfqQuery(rfqId, partId, input.subject().trim(), side,
                Caller.requireUserId(), now));
        addMessage(rfq, query, side, input.message(), now);
        audit.record("RFQ_QUERY_RAISED", "rfq", rfq.getId(), rfq.getCustomerId(), null, query.auditView());
        if (rfq.getStatus() == RfqStatus.IN_REVIEW) {
            transitions.moveAsSystem(rfq, "queries-opened", "Query raised: " + query.getSubject());
        }
        tellOtherSide(rfq, query, side, "New query on " + RfqNotices.number(rfq) + ": " + query.getSubject(),
                input.message().body());
        return view(rfq);
    }

    @Transactional
    public RfqQueries reply(UUID rfqId, UUID queryId, QueryMessageInput input) {
        Rfq rfq = rules.visible(rfqId);
        RfqQuery.Side side = requireQuerySide();
        requireReviewable(rfq);
        RfqQuery query = query(rfqId, queryId);
        if (query.getStatus() != RfqQuery.Status.OPEN) {
            throw new BusinessException("QUERY_CLOSED", HttpStatus.CONFLICT, "This query is closed");
        }
        addMessage(rfq, query, side, input, Instant.now());
        tellOtherSide(rfq, query, side, "Reply on " + RfqNotices.number(rfq) + ": " + query.getSubject(),
                input.body());
        return view(rfq);
    }

    @Transactional
    public RfqQueries close(UUID rfqId, UUID queryId) {
        Rfq rfq = rules.visible(rfqId);
        RfqQuery query = query(rfqId, queryId);
        if (!mayClose(query)) {
            throw Caller.forbidden();
        }
        if (query.getStatus() != RfqQuery.Status.OPEN) {
            return view(rfq);
        }
        Map<String, Object> before = query.auditView();
        query.close(Caller.requireUserId(), Instant.now());
        queries.saveAndFlush(query);
        audit.record("RFQ_QUERY_CLOSED", "rfq", rfq.getId(), rfq.getCustomerId(), before, query.auditView());
        if (rfq.getStatus() == RfqStatus.QUERIES_OPEN
                && queries.countByRfqIdAndStatus(rfqId, RfqQuery.Status.OPEN) == 0) {
            transitions.moveAsSystem(rfq, "queries-closed", "All queries answered");
        }
        return view(rfq);
    }

    @Transactional
    public RfqQueries reopen(UUID rfqId, UUID queryId) {
        Rfq rfq = rules.visible(rfqId);
        if (!staffMayQuery()) {
            throw Caller.forbidden();
        }
        requireReviewable(rfq);
        RfqQuery query = query(rfqId, queryId);
        if (query.getStatus() == RfqQuery.Status.OPEN) {
            return view(rfq);
        }
        Map<String, Object> before = query.auditView();
        query.reopen();
        queries.save(query);
        audit.record("RFQ_QUERY_REOPENED", "rfq", rfq.getId(), rfq.getCustomerId(), before, query.auditView());
        if (rfq.getStatus() == RfqStatus.IN_REVIEW) {
            transitions.moveAsSystem(rfq, "queries-opened", "Query reopened: " + query.getSubject());
        }
        return view(rfq);
    }

    private void addMessage(Rfq rfq, RfqQuery query, RfqQuery.Side side, QueryMessageInput input, Instant now) {
        UUID attachment = input.attachmentFileId();
        if (attachment != null) {
            rules.requireUsableFile(rfq, attachment);
        }
        UUID markupFile = null;
        Integer markupPage = null;
        String markupAreas = null;
        RfqMarkupInput markup = input.markup();
        if (markup != null) {
            FileInfo file = requirePagedFile(rfq, markup.fileId(), attachment);
            int pages = pageImages.sizes(contents.read(file.id()), file.contentType()).size();
            if (markup.page() > pages) {
                throw new BusinessException("PAGE_NOT_FOUND", HttpStatus.BAD_REQUEST, "The drawing has " + pages
                        + " page" + (pages == 1 ? "" : "s"));
            }
            markupFile = file.id();
            markupPage = markup.page();
            markupAreas = markup.areas().stream().map(RfqEngineeringService::area).collect(Collectors.joining(";"));
        }
        messages.save(new RfqQueryMessage(query.getId(), side, Caller.requireUserId(), input.body().trim(),
                attachment, markupFile, markupPage, markupAreas, now));
        Map<String, Object> before = query.auditView();
        query.message(side, now);
        queries.save(query);
        Map<String, Object> after = new LinkedHashMap<>(query.auditView());
        after.put("message", input.body().trim());
        after.put("attachmentFileId", attachment);
        after.put("markupFileId", markupFile);
        audit.record("RFQ_QUERY_MESSAGE", "rfq", rfq.getId(), rfq.getCustomerId(), before, after);
    }

    private static String area(RfqMarkupAreaInput area) {
        double slack = 0.0001;
        boolean valid = area.x() >= 0 && area.y() >= 0 && area.width() > 0.002 && area.height() > 0.002
                && area.x() + area.width() <= 1 + slack && area.y() + area.height() <= 1 + slack;
        if (!valid) {
            throw new BusinessException("AREA_INVALID", HttpStatus.BAD_REQUEST,
                    "A marked area must lie on the page and be larger than a dot");
        }
        return String.format(Locale.ROOT, "%.5f,%.5f,%.5f,%.5f", area.x(), area.y(), area.width(), area.height());
    }

    private void tellOtherSide(Rfq rfq, RfqQuery query, RfqQuery.Side side, String subject, String body) {
        if (side == RfqQuery.Side.STAFF) {
            notices.tellClient(rfq, subject, "factoryHub's engineers wrote on your RFQ " + RfqNotices.number(rfq)
                    + " (\"" + rfq.getTitle() + "\"), query \"" + query.getSubject() + "\":\n\n" + body
                    + "\n\nSign in to factoryHub to answer it under the RFQ's Queries.");
        } else {
            notices.tellEngineering(rfq, subject, rfq.getCompanyName() + " wrote on " + RfqNotices.number(rfq)
                    + ", query \"" + query.getSubject() + "\":\n\n" + body);
        }
    }

    // ---- Views and metrics (ST-16.3) ------------------------------------------------------------------

    private RfqQueries view(Rfq rfq) {
        List<RfqQuery> threads = queries.findByRfqIdOrderByRaisedAtDesc(rfq.getId());
        Map<UUID, List<RfqQueryMessage>> byQuery = messages.findByQueryIdInOrderBySentAt(threads.stream()
                .map(RfqQuery::getId).toList()).stream()
                .collect(Collectors.groupingBy(RfqQueryMessage::getQueryId));
        Map<UUID, String> labels = parts.findByRfqIdOrderByPosition(rfq.getId()).stream()
                .collect(Collectors.toMap(Part::getId, Part::label));
        Instant now = Instant.now();
        boolean reviewable = RfqStatus.REVIEWABLE.contains(rfq.getStatus());
        boolean mayQuery = mayQuery();
        List<RfqQueryView> views = threads.stream().map(query -> {
            boolean open = query.getStatus() == RfqQuery.Status.OPEN;
            List<RfqQueryMessageView> thread = byQuery.getOrDefault(query.getId(), List.of()).stream()
                    .map(this::message).toList();
            return new RfqQueryView(query.getId(), query.getPartId(), labels.get(query.getPartId()),
                    query.getSubject(), query.getStatus().name(), query.getRaisedSide().name(),
                    name(query.getRaisedBy()), query.getRaisedAt(), query.getAnsweredAt(),
                    open ? awaiting(query).name() : null, open ? query.getLastMessageAt() : null,
                    overdue(query, now), query.getClosedAt(), name(query.getClosedBy()), thread,
                    open && reviewable && mayQuery, open && mayClose(query),
                    !open && reviewable && staffMayQuery());
        }).toList();
        Stats stats = Stats.of(threads, now);
        return new RfqQueries(views, stats.open, stats.closed, stats.overdue, stats.averageResponseHours,
                stats.oldestOpenHours, reviewable && mayQuery, QUERY_SLA.toHours());
    }

    @Transactional(readOnly = true)
    public List<RfqQueryMetrics> metrics() {
        RfqRules.requireStaff(Permissions.RFQ_VIEW);
        Map<UUID, List<RfqQuery>> byEngineer = new LinkedHashMap<>();
        for (Object[] row : queries.findWithEngineer()) {
            byEngineer.computeIfAbsent((UUID) row[1], id -> new ArrayList<>()).add((RfqQuery) row[0]);
        }
        Instant now = Instant.now();
        return byEngineer.entrySet().stream().map(entry -> {
            Stats stats = Stats.of(entry.getValue(), now);
            int awaitingUs = (int) entry.getValue().stream().filter(query -> query.getStatus() == RfqQuery.Status.OPEN
                    && awaiting(query) == RfqQuery.Side.STAFF).count();
            RfqPerson engineer = presenter.person(entry.getKey());
            return new RfqQueryMetrics(engineer == null ? new RfqPerson(entry.getKey(), "Unknown") : engineer,
                    stats.open, awaitingUs, stats.open - awaitingUs, stats.overdue, stats.closed,
                    stats.averageResponseHours, stats.oldestOpenHours);
        }).sorted(Comparator.comparingInt(RfqQueryMetrics::overdue).reversed()
                .thenComparing(metrics -> metrics.engineer().name())).toList();
    }

    private record Stats(int open, int closed, int overdue, Double averageResponseHours, Double oldestOpenHours) {

        static Stats of(List<RfqQuery> threads, Instant now) {
            int open = 0;
            int overdue = 0;
            long answered = 0;
            long responseSeconds = 0;
            long oldest = -1;
            for (RfqQuery query : threads) {
                if (query.getAnsweredAt() != null) {
                    answered++;
                    responseSeconds += Duration.between(query.getRaisedAt(), query.getAnsweredAt()).toSeconds();
                }
                if (query.getStatus() == RfqQuery.Status.OPEN) {
                    open++;
                    oldest = Math.max(oldest, Duration.between(query.getRaisedAt(), now).toSeconds());
                    if (RfqEngineeringService.overdue(query, now)) {
                        overdue++;
                    }
                }
            }
            return new Stats(open, threads.size() - open, overdue,
                    answered == 0 ? null : hours(responseSeconds / (double) answered),
                    oldest < 0 ? null : hours(oldest));
        }

        private static double hours(double seconds) {
            return Math.round(seconds / 360.0) / 10.0;
        }
    }

    private static RfqQuery.Side awaiting(RfqQuery query) {
        return query.getLastMessageSide() == RfqQuery.Side.STAFF ? RfqQuery.Side.CUSTOMER : RfqQuery.Side.STAFF;
    }

    private static boolean overdue(RfqQuery query, Instant now) {
        return query.getStatus() == RfqQuery.Status.OPEN
                && Duration.between(query.getLastMessageAt(), now).compareTo(QUERY_SLA) > 0;
    }

    private RfqQueryMessageView message(RfqQueryMessage message) {
        RfqMarkup markup = null;
        if (message.getMarkupFileId() != null) {
            List<RfqMarkupArea> areas = new ArrayList<>();
            for (String text : message.getMarkupAreas().split(";")) {
                String[] values = text.split(",");
                areas.add(new RfqMarkupArea(Double.parseDouble(values[0]), Double.parseDouble(values[1]),
                        Double.parseDouble(values[2]), Double.parseDouble(values[3])));
            }
            String fileName = files.find(message.getMarkupFileId()).map(FileInfo::fileName).orElse("Drawing");
            markup = new RfqMarkup(message.getMarkupFileId(), fileName, message.getMarkupPage(), areas);
        }
        FileInfo attachment = message.getAttachmentFileId() == null ? null
                : files.find(message.getAttachmentFileId()).orElse(null);
        return new RfqQueryMessageView(message.getId(), message.getSide().name(), name(message.getAuthorId()),
                message.getBody(), attachment, markup, message.getSentAt());
    }

    // ---- Page images of the RFQ's drawings, for mark-ups ----------------------------------------------

    @Transactional(readOnly = true)
    public List<RfqPageSize> pages(UUID rfqId, UUID fileId) {
        Rfq rfq = rules.visible(rfqId);
        FileInfo file = requirePagedFile(rfq, fileId, null);
        return pageImages.sizes(contents.read(fileId), file.contentType()).stream()
                .map(size -> new RfqPageSize(size.width(), size.height())).toList();
    }

    @Transactional(readOnly = true)
    public byte[] page(UUID rfqId, UUID fileId, int page) {
        Rfq rfq = rules.visible(rfqId);
        FileInfo file = requirePagedFile(rfq, fileId, null);
        return pageImages.preview(contents.read(fileId), file.contentType(), page);
    }

    /** A PDF, JPG or PNG on a part of the RFQ, attached to one of its queries, or the attachment being sent. */
    private FileInfo requirePagedFile(Rfq rfq, UUID fileId, UUID sendingAttachment) {
        boolean onRfq = rules.onRfq(rfq.getId()).contains(fileId) || Objects.equals(fileId, sendingAttachment)
                || messages.existsByQueryIdInAndAttachmentFileId(queries.findByRfqIdOrderByRaisedAtDesc(rfq.getId())
                        .stream().map(RfqQuery::getId).toList(), fileId);
        FileInfo file = onRfq ? files.find(fileId).orElse(null) : null;
        if (file == null) {
            throw new BusinessException("FILE_NOT_ON_RFQ", HttpStatus.NOT_FOUND, "No such drawing on this RFQ");
        }
        if (!DrawingPages.PAGED.contains(file.contentType())) {
            throw new BusinessException("NO_PAGE_IMAGES", HttpStatus.BAD_REQUEST,
                    "Only PDF, JPG and PNG drawings can be marked up");
        }
        return file;
    }

    // ---- Rules ----------------------------------------------------------------------------------------

    private static boolean staffMayQuery() {
        return Caller.isStaff() && (Caller.hasPermission(Permissions.RFQ_ENGINEER)
                || Caller.hasPermission(Permissions.RFQ_INTAKE));
    }

    private static boolean mayQuery() {
        return RfqRules.isCustomer() ? Caller.hasPermission(Permissions.RFQ_RAISE) : staffMayQuery();
    }

    /** Staff close any thread; the customer closes the threads it raised. */
    private static boolean mayClose(RfqQuery query) {
        if (RfqRules.isCustomer()) {
            return Caller.hasPermission(Permissions.RFQ_RAISE) && query.getRaisedSide() == RfqQuery.Side.CUSTOMER;
        }
        return staffMayQuery();
    }

    private static RfqQuery.Side requireQuerySide() {
        if (!mayQuery()) {
            throw Caller.forbidden();
        }
        return RfqRules.isCustomer() ? RfqQuery.Side.CUSTOMER : RfqQuery.Side.STAFF;
    }

    private static void requireReviewable(Rfq rfq) {
        if (!RfqStatus.REVIEWABLE.contains(rfq.getStatus())) {
            throw new BusinessException("RFQ_NOT_IN_REVIEW", HttpStatus.CONFLICT,
                    "Queries are raised and answered while the RFQ is in review or with vendors");
        }
    }

    private RfqQuery query(UUID rfqId, UUID queryId) {
        return queries.findByIdAndRfqId(queryId, rfqId).orElseThrow(() -> new BusinessException("QUERY_NOT_FOUND",
                HttpStatus.NOT_FOUND, "Query not found"));
    }

    private String name(UUID userId) {
        return userId == null ? null : users.find(userId).map(UserDirectory.Contact::displayName).orElse(null);
    }
}
