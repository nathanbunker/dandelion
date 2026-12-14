# InteropHub: shared knowledge that people and agents work from

Nathan also uses InteropHub, a web app he built for his work with a standards community. You've
seen it. This is a high-level description of what it does and how it fits with Dandelion, so
you and your agent can judge whether the idea is worth using, for example with the city
government you work with.

**It isn't packaged for a second install.** It runs as one installation, with its owner's
branding, vocabulary and data model built in. Adapting it would be a real project, probably not a
hard one. Take the ideas first, then decide whether to adapt the code or build something
lighter.

## The problem it solves

Dandelion holds *one person's* work: their projects, their next actions, their day. But much of
that work is about shared subjects that many people touch, such as a standard being developed, a
partner organization, or a system being rolled out. Knowledge about those subjects tends to
scatter across email, meeting notes and people's heads. An agent starting a session has none of
it.

InteropHub keeps that shared knowledge in one governed place, written so both people and agents
can use it. Then it connects each shared subject to the personal work in Dandelion.

## The pieces

**Topic Spaces.** A space is a governed area with its own purpose, audience, visibility (public
or members only), membership and administrators. Each topic belongs to exactly one space. Topics
in different spaces can still be linked to each other.

**Topics.** A topic is one shared subject. It has:
- a code and a name, a summary and a description, search keywords
- a stage and a path (where it is in its lifecycle)
- neighborhood tags
- editors: its champions and supporters
- followers, and the meetings where it came up

Relationships between topics are curated on purpose, in a periodic review round, rather than
added ad hoc.

**Meetings.** Recurring meetings have agendas built from topics, live notes, and attendance. The
record of what was discussed lives in InteropHub, attached to the topics. It doesn't sit in
someone's notebook.

**Topic References: the knowledge agents use.** A Topic Reference is a living guide for one
topic: what it is, the decisions so far, how it works, the open questions.
- It's written in Markdown in a working folder, usually with an agent doing much of the drafting
  and the person reviewing.
- It's built into a web guide, published under a version label (`v0.1.0`, …) plus `latest`, and
  registered on its topic.
- Readers sign in through InteropHub and comment on specific places in the guide. Everyone on the
  topic sees the comments.
- The authors, or their agents through the API, go through the comments. They reply, record a
  disposition and a short change note ("Language updated to require secure transport"), and
  close them.

So the guide is both the agent's briefing material and the group's review surface. A guide can be
private to its authors while it's young, and opened up later.

**An API and an MCP server.** Agents work in InteropHub the same way they work in Dandelion:
- They read topics and spaces, create and update topics (dry-run first, with a conflict check),
  upload guides, and handle comments.
- Access is a personal access token with scopes, kept in an environment variable and never
  pasted into a chat.
- Every API change is recorded with the account and token that made it.
- The same "propose, then write" rule applies.

## How it connects to Dandelion

1. **Topics become shared projects.** InteropHub pushes its topics (and contacts and who is
   assigned to what) into a shared Dandelion workspace through a write-only sync API. It uses
   stable external ids, so a topic always maps to the same shared project.
2. **Personal projects link to shared topics.** A person's private project (say, "Outreach to
   partner organizations") links to the many shared topic projects it touches.
3. **One action, two places.** An action done for a topic is recorded in the private project
   *and* the shared topic project, as a single linked action. Each person still plans their own
   day, while the topic shows everyone's work on it.
4. **Folders tie it together.** A topic project's folder in Dandelion points to the working
   folder where its notes, documents and Topic Reference sources live. **Start Claude Code** on
   any action about that topic opens an agent in that folder, with the guide and notes at hand.

The result: when an agent starts on "prepare for the meeting with partner X", it has three
sources:
- the topic's working folder and published guide (InteropHub)
- the person's own actions and history on it (Dandelion)
- everyone else's actions on the shared topic (Dandelion)

## Why this might fit a city government

A city has many long-lived shared subjects: programs, systems, ordinances, capital projects,
partner agencies. Staff turn over, and agents are only as good as the context they're given. The
pattern maps directly:

| InteropHub | In a city |
|---|---|
| Topic Space | a department, a program area, or a cross-department initiative (public or staff-only) |
| Topic | one system, program, project, policy or partner |
| Meeting agendas and notes on topics | standing meetings whose decisions stay findable by subject |
| Topic Reference | the living "how this works and what's been decided" guide: onboarding for new staff, and briefing material for agents |
| Comments with dispositions | structured review by stakeholders, with a record of what changed and why |
| Sync into Dandelion | each person's daily work stays personal, while the subject shows everyone's work |

Ways to start small, without InteropHub:
- One folder per topic, each with a `README.md` guide and an `AGENTS.md` that says how agents
  should use it.
- A Dandelion project per topic, with that folder set as its primary folder.

That gets you most of the agent benefit on day one. A hub adds governance, shared review,
meeting history and the sync, and it's worth it once several people work the same topics.

## If you want to adapt the real thing

Talk to Nathan first. In broad terms:
- InteropHub is a Java web app (Tomcat, MySQL) with magic-link sign-in.
- It carries its first community's branding and some of its original vocabulary in names and
  tables.
- Its Topic Reference build and publishing tools are separate projects.
- A second install would need those generalized (branding, names, default spaces), its own
  hosting, and its own sync key into Dandelion.

Nathan has never done that, but nothing in the design ties it to one community.
