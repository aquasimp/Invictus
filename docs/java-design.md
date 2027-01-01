# Java design and viva guide

Spring MVC controllers construct authorized view models and escaped JSON payloads. Services own transactions and call JDBC repositories. Campus event mutations lock the parent event row so concurrent signups enforce capacity accurately. `EventGate` coordinates check-in, submission revisions, and publication for the built-in hackathon. Export classes generate QR passes, CSV rosters, OpenPDF certificates, and MIME email drafts.

Password sign-in and registration live in `AccountController`, OAuth flows live in `SocialController` and `SocialProviders`, and `AdminController` manages staff accounts, passwords, and homepage configuration. Live judging follows judge access, and publication freezes panel membership.

### Class diagram

```mermaid
classDiagram
    class Account {
        <<abstract>>
        -long id
        -String name
        -String email
        +deskPath() String
    }
    Account <|-- Organiser
    Account <|-- Participant
    Account <|-- Judge
    Workspace ..> Account : resolves signed-in role
    class RankingPolicy {
        <<interface>>
        +rank(entries) List
    }
    RankingPolicy <|.. CommonPanelRanking
    PublicationService --> RankingPolicy : ranks current revisions
    PublicationService --> EventGate : locks event
    CompetitionService --> EventGate : checks cutoff
    CompetitionService ..> Scorecard : records review
    Scorecard ..> EventRuleException : rejects invalid dimensions
    RuleAdvice ..> EventRuleException : renders rejection
    CertificateEmail --> CertificatePdf : attaches credential
```

### OOP choices

| Concept | Where to read the code | Why Invictus uses it |
| --- | --- | --- |
| Inheritance | [Account and its permitted roles](../src/main/java/college/invictus/domain/Account.java) | Shared identity fields across roles; each subclass defines its own workspace. |
| Polymorphism | [AccountController](../src/main/java/college/invictus/web/AccountController.java) | After authentication, `actor.deskPath()` dispatches to the signed-in role. |
| Encapsulation | [Scorecard](../src/main/java/college/invictus/domain/Scorecard.java) | Constructor validates bounds and feedback; scoring method owns rubric weights. |
| Interface and Strategy | [RankingPolicy](../src/main/java/college/invictus/domain/RankingPolicy.java) and [CommonPanelRanking](../src/main/java/college/invictus/domain/CommonPanelRanking.java) | Both the live leaderboard and final publication use the same ranking contract. |
| Composition | [CertificateEmail](../src/main/java/college/invictus/export/CertificateEmail.java) | Email drafts compose the PDF generator to attach the exact downloadable certificate. |
| Custom exception | [EventRuleException](../src/main/java/college/invictus/domain/EventRuleException.java) and [RuleAdvice](../src/main/java/college/invictus/web/RuleAdvice.java) | Services reject rule violations and roll back transactions; the web layer renders actionable feedback. |

### 15 likely viva questions

1. **Where does Invictus use inheritance?** `Organiser`, `Participant`, and `Judge` extend the sealed `Account` class (`Admin` further extends `Organiser`), inheriting identity fields while supplying role-specific workspace paths.
2. **Where does runtime polymorphism occur?** After login, `actor.deskPath()` routes an admin to `/admin`, an organiser to `/organiser`, a judge to `/judge`, and a participant to `/participant` through an `Account` reference.
3. **What does a scorecard encapsulate?** Three integer scores between 0 and 10 plus required feedback. Its constructor enforces bounds and `weighted()` computes the total out of 100.
4. **Why make ranking an interface?** Both the live board and final publication depend on `RankingPolicy`, so tie-break or rubric ordering can change behind the same contract.
5. **Why a custom exception?** `EventRuleException` represents recoverable rule rejections such as a full team or expired cutoff. Spring rolls back the transaction and `RuleAdvice` renders an actionable page.
6. **What happens when two people claim the last team place?** Both transactions lock the parent event row before checking capacity. The second reads the committed state and rejects the overflow entry.
7. **Which clock decides whether a project arrived in time?** The server samples its injected `Clock` after taking the event lock. Receipts must be strictly before the deadline; the UI formats times in IST.
8. **How are deadline disputes resolved?** Every accepted revision carries a timestamped receipt. Deadline edits record the old cutoff, new cutoff, organiser, and reason in the event feed.
9. **How do you protect a teammate's recent edit?** Submission forms include the expected revision number. Conflicting stale edits are rejected, while identical retries in the open window return the original receipt.
10. **Why does a revision need fresh reviews?** Scorecards reference a specific project revision so prior evidence remains attached to the version the judge reviewed.
11. **How do you compare teams with different review counts?** Provisional standings use mean scores via exact integer cross-products. Final publication requires every judge to review every current project.
12. **How are ties resolved?** Compare weighted mean, then mean impact, then mean execution. Still-equal teams share a rank, so two joint first places are followed by third.
13. **How does check-in handle a duplicate scan?** Each QR encodes an opaque reference. The update writes the check-in timestamp only when null, keeping the first scan time.
14. **Why is publication transactional?** Eligibility decisions, certificate records, and the publication timestamp commit atomically. Repeat requests return the existing count and lock further edits.
15. **How do you demonstrate these rules?** `RankingTest` checks ties, `EventWorkflowTest` checks cutoffs and issuance, `PrivateEventTest` races two joins, `SocialSignInTest` checks mocked OAuth flows, and `WebFlowTest` exercises HTTP journeys. Run `./mvnw verify`.
