// Turns a flat list of conversation tweets (from `bird thread --json`) into
// the author's thread plus a tree of replies, rendered as markdown.

const MAX_TOP_REPLIES = 60;   // direct replies to the author's tweets
const MAX_CHILDREN = 5;       // replies shown under each reply
const MAX_DEPTH = 3;

const byTime = (a, b) => (Date.parse(a.createdAt) || 0) - (Date.parse(b.createdAt) || 0);
const byLikes = (a, b) => (b.likeCount || 0) - (a.likeCount || 0) || byTime(a, b);

/**
 * @param tweets   every tweet bird returned for the conversation (any order, may repeat)
 * @param targetId the tweet the user saved (may be the root or any tweet of the thread)
 * @returns {{ chain: object[], replies: object[], replyCount: number }}
 *   chain: the author's tweets in order; replies: top-level reply nodes, each { tweet, parentIndex, children }
 */
function buildConversation(tweets, targetId) {
    const byId = new Map();
    for (const t of tweets) if (t && t.id && !byId.has(t.id)) byId.set(t.id, t);
    const all = [...byId.values()];

    const target = byId.get(targetId) || all[0];
    if (!target) return { chain: [], replies: [], replyCount: 0 };
    const root = byId.get(target.conversationId) || target;
    const author = root.author?.username;

    // The author's thread: the root plus every author tweet that answers a tweet already in it.
    const chainIds = new Set([root.id]);
    for (let changed = true; changed;) {
        changed = false;
        for (const t of all) {
            if (!chainIds.has(t.id) && t.author?.username === author && chainIds.has(t.inReplyToStatusId)) {
                chainIds.add(t.id);
                changed = true;
            }
        }
    }
    const chain = all.filter(t => chainIds.has(t.id)).sort(byTime);
    const indexOf = new Map(chain.map((t, i) => [t.id, i]));

    const children = new Map();
    for (const t of all) {
        if (chainIds.has(t.id) || !t.inReplyToStatusId) continue;
        const list = children.get(t.inReplyToStatusId) || [];
        list.push(t);
        children.set(t.inReplyToStatusId, list);
    }

    let replyCount = 0;
    const node = (t, depth) => {
        replyCount++;
        const kids = depth < MAX_DEPTH ? (children.get(t.id) || []).sort(byLikes).slice(0, MAX_CHILDREN) : [];
        return { tweet: t, children: kids.map(k => node(k, depth + 1)) };
    };

    const top = chain.flatMap(c => children.get(c.id) || []).sort(byLikes).slice(0, MAX_TOP_REPLIES);
    const replies = top.map(t => ({ ...node(t, 1), parentIndex: indexOf.get(t.inReplyToStatusId) }));
    return { chain, replies, replyCount };
}

function quoteLines(text, depth) {
    const prefix = '> '.repeat(depth);
    return text.split('\n').map(l => (prefix + l).trimEnd()).join('\n');
}

// X prefixes replies with "@who @else"; the nesting already shows who they answer.
function stripLeadingMentions(text) {
    const s = (text || '').trim();
    const stripped = s.replace(/^(?:@\w+[\s,]+)+/, '');
    return stripped.trim() ? stripped : s;
}

function replyMarkdown(n, depth, chainLength) {
    const t = n.tweet;
    const name = (t.author?.name || t.author?.username || '').replace(/\*/g, '');
    const meta = [];
    if (t.likeCount) meta.push(`♥ ${t.likeCount}`);
    if (depth === 1 && chainLength > 1 && n.parentIndex > 0) meta.push(`sobre el tweet ${n.parentIndex + 1}`);
    const header = `**${name}** (@${t.author?.username || '?'})` + (meta.length ? ' · ' + meta.join(' · ') : '');

    let md = quoteLines(header, depth) + '\n' + quoteLines('', depth) + '\n' + quoteLines(stripLeadingMentions(t.text), depth);
    for (const c of n.children) {
        md += '\n' + quoteLines('', depth) + '\n' + replyMarkdown(c, depth + 1, chainLength);
    }
    return md;
}

/** Markdown for the "Respuestas" section, or '' when nobody replied. */
function repliesMarkdown(conv) {
    if (!conv.replies.length) return '';
    let md = `## Respuestas (${conv.replyCount})\n\n`;
    for (const r of conv.replies) md += replyMarkdown(r, 1, conv.chain.length) + '\n\n';
    return md;
}

module.exports = { buildConversation, repliesMarkdown };
