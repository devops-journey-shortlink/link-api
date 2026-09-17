package com.shortlink.linkapi.web;

import com.shortlink.linkapi.error.ApiException;
import com.shortlink.linkapi.link.ClickRecorder;
import com.shortlink.linkapi.link.Link;
import com.shortlink.linkapi.link.LinkService;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.util.regex.Pattern;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * The hot path - FR-3 and FR-4, governed by IRD-001 section 6.
 *
 * <p>Every short link published to Facebook, Zalo, SMS or a printed QR code resolves here, with
 * no frontend hop and no authentication in between. This is the one endpoint in the system that
 * does not return JSON on success, and the one that must not depend on anything optional.
 */
@RestController
public class RedirectController {

    /**
     * IRD-001 section 8. A code outside this shape is answered 404 without a database lookup:
     * it cannot match a generated code, and rejecting it early keeps junk traffic off the
     * connection pool that real redirects share.
     */
    private static final Pattern VALID_CODE = Pattern.compile("[A-Za-z0-9]{1,10}");

    private final LinkService links;
    private final ClickRecorder clickRecorder;

    public RedirectController(LinkService links, ClickRecorder clickRecorder) {
        this.links = links;
        this.clickRecorder = clickRecorder;
    }

    @GetMapping("/r/{code}")
    public ResponseEntity<Void> redirect(@PathVariable String code, HttpServletRequest request) {
        if (!VALID_CODE.matcher(code).matches()) {
            // 404, and the input is never echoed back (IRD-001 section 8).
            throw ApiException.notFound();
        }

        Link link = links.resolveForRedirect(code);

        // Queued, not written. The request thread hands the click over and returns; a failure
        // inside the recorder cannot reach this method, which is what DOP-001 AC-6 requires.
        // This is the last statement before the response is built, so nothing on the analytics
        // path can delay or change the redirect.
        // (GAP) getRemoteAddr is the socket peer. Behind the Week 3 ingress that peer is the
        // proxy, not the visitor, and X-Forwarded-For is spoofable unless the proxy is trusted.
        // IRD-001 does not yet say which of the two to trust; that decision belongs in the IRD
        // before this service runs behind a load balancer.
        clickRecorder.record(link.getId(), request.getHeader(HttpHeaders.USER_AGENT), request.getRemoteAddr());

        return ResponseEntity.status(HttpStatus.FOUND) // 302
                .location(URI.create(link.getOriginalUrl()))
                // 302 and no-store together, and both for the same reason: a cached redirect
                // stops the click counting AND makes the destination unchangeable, because the
                // browser never asks again. A 301 here would quietly break the product.
                .cacheControl(org.springframework.http.CacheControl.noStore())
                .build();
    }
}
