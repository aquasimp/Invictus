package college.invictus.service;

import college.invictus.data.EventStore;
import college.invictus.domain.EventRuleException;
import java.time.Clock;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** All event mutations take this same row lock inside their transaction. */
@Component
public class EventGate {
    private final JdbcTemplate db;
    private final EventStore store;
    private final Clock clock;
    public EventGate(JdbcTemplate db, EventStore store, Clock clock) { this.db=db; this.store=store; this.clock=clock; }
    public EventStore.Event locked() {
        db.queryForObject("select id from event_state where id=1 for update",Integer.class);
        return store.event();
    }
    public EventStore.Event mutable() {
        var event=locked();
        if (event.published()!=null) throw new EventRuleException("Final results are published. The event record is closed.");
        return event;
    }
    public void accepting() {
        if (!clock.instant().isBefore(mutable().deadline())) throw new EventRuleException("The event deadline has passed.");
    }
}

