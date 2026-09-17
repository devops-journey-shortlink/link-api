package com.shortlink.linkapi.web;

import com.shortlink.linkapi.link.LinkService;
import com.shortlink.linkapi.web.dto.CreateLinkRequest;
import com.shortlink.linkapi.web.dto.CreateLinkResponse;
import com.shortlink.linkapi.web.dto.LinkResponse;
import com.shortlink.linkapi.web.dto.StatsResponse;
import jakarta.validation.Valid;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The creator-facing endpoints from IRD-001 section 4. This class translates HTTP and nothing
 * else: every rule, including the ownership check, lives in {@link LinkService}.
 *
 * <p>Two details here are contract rather than style:
 *
 * <p>The id arrives as a String, not a UUID. If Spring parsed it, a malformed id would answer
 * 400 and an unknown one 404 - and that difference tells a prober whether their guess had the
 * right shape. The service parses it and answers 404 either way.
 *
 * <p>X-Manage-Token is declared optional. Making it required would have Spring reject a missing
 * header with 400 before any handler runs, while IRD-001 section 4 requires 404: to a caller
 * without the token, a link that exists and one that never existed must be indistinguishable.
 */
@RestController
@RequestMapping("/links")
public class LinkController {

    private static final String MANAGE_TOKEN_HEADER = "X-Manage-Token";

    private final LinkService links;

    public LinkController(LinkService links) {
        this.links = links;
    }

    /** FR-1. 201 with the full shortUrl and the one and only copy of the manage token. */
    @PostMapping
    public ResponseEntity<CreateLinkResponse> create(@Valid @RequestBody CreateLinkRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(links.create(request));
    }

    @GetMapping("/{id}")
    public LinkResponse get(@PathVariable String id,
                            @RequestHeader(value = MANAGE_TOKEN_HEADER, required = false) String manageToken) {
        return links.get(id, manageToken);
    }

    /**
     * FR-5. from and to are optional; IRD-001 section 4 defaults the range to the last 30 days.
     * An unparseable date is 400 VALIDATION_FAILED via the global handler - that is a
     * caller-shape problem, not an ownership one, and revealing it leaks nothing about the link.
     */
    @GetMapping("/{id}/stats")
    public StatsResponse stats(@PathVariable String id,
                               @RequestHeader(value = MANAGE_TOKEN_HEADER, required = false) String manageToken,
                               @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                               @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return links.stats(id, manageToken, from, to);
    }

    /** FR-6. Soft delete, so 204 with the row still present and is_active false. */
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> disable(@PathVariable String id,
                                        @RequestHeader(value = MANAGE_TOKEN_HEADER, required = false) String manageToken) {
        links.disable(id, manageToken);
        return ResponseEntity.noContent().build();
    }
}
