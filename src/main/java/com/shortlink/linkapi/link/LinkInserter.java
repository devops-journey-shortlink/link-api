package com.shortlink.linkapi.link;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * One insert attempt, in its own transaction. This class exists only so that the collision
 * retry in {@link LinkService} can work at all.
 *
 * <p>PostgreSQL marks a transaction as failed the moment any statement in it raises an error.
 * If the retry loop ran inside a single transaction, the first unique-constraint violation
 * would poison it, and every subsequent attempt would fail with "current transaction is
 * aborted" no matter how good the next code was. REQUIRES_NEW gives each attempt a clean
 * transaction that can fail without taking the next one with it.
 *
 * <p>saveAndFlush, not save: save may defer the INSERT until the transaction commits, which
 * would raise the violation outside the try block that is meant to catch it.
 */
@Component
public class LinkInserter {

    private final LinkRepository links;

    public LinkInserter(LinkRepository links) {
        this.links = links;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Link insert(Link link) {
        return links.saveAndFlush(link);
    }
}
