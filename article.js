// X Articles come as a Draft.js content_state: text blocks with inline style and entity
// ranges, plus "atomic" blocks that embed an entity (image, quoted tweet, code, divider).

/**
 * @param article    raw article_results.result from `bird read --json-full`
 * @param fetchTweet (id) => tweet in bird's JSON shape, or null; used for quoted tweets
 * @returns markdown, or null when the article has no content_state
 */
function parseArticleContent(article, fetchTweet = () => null) {
    if (!article.content_state) return null;
    const { blocks, entityMap } = article.content_state;
    if (!blocks) return null;

    const mediaUrl = {};
    for (const m of article.media_entities || []) {
        if (m.media_id && m.media_info?.original_img_url) mediaUrl[m.media_id] = m.media_info.original_img_url;
    }
    // entityMap is a list of { key, value } (older payloads use an object keyed by key)
    const entities = {};
    for (const [k, e] of Object.entries(entityMap || {})) {
        if (e && e.value) entities[String(e.key ?? k)] = e.value;
        else if (e) entities[k] = e;
    }

    let md = '';
    let list = null; // 'ul' | 'ol' while inside a list, so lists stay tight
    const endList = () => { if (list) { md += '\n'; list = null; } };

    for (const block of blocks) {
        const text = styled(block, entities);
        switch (block.type) {
            case 'header-one': endList(); md += `# ${text}\n\n`; break;
            case 'header-two': endList(); md += `## ${text}\n\n`; break;
            case 'header-three': endList(); md += `### ${text}\n\n`; break;
            case 'blockquote': endList(); md += `> ${text}\n\n`; break;
            case 'unordered-list-item':
                if (list !== 'ul') { endList(); list = 'ul'; }
                md += `- ${text}\n`;
                break;
            case 'ordered-list-item':
                if (list !== 'ol') { endList(); list = 'ol'; }
                md += `1. ${text}\n`;
                break;
            case 'code-block': endList(); md += '```\n' + block.text + '\n```\n\n'; break;
            case 'atomic':
                endList();
                for (const r of block.entityRanges || []) md += atomic(entities[String(r.key)], mediaUrl, fetchTweet);
                break;
            default:
                endList();
                md += text.trim() ? `${text}\n\n` : '\n';
        }
    }
    endList();
    return md;
}

function atomic(entity, mediaUrl, fetchTweet) {
    if (!entity) return '';
    const data = entity.data || {};
    switch (entity.type) {
        case 'MEDIA':
            return (data.mediaItems || [])
                .map(m => mediaUrl[m.mediaId])
                .filter(Boolean)
                .map(url => `![](${url})\n\n`).join('');
        case 'MARKDOWN': {
            const src = (data.markdown || '').trim();
            if (!src) return '';
            // Usually already a fenced block; fence it if not so it renders verbatim.
            return (src.startsWith('```') ? src : '```\n' + src + '\n```') + '\n\n';
        }
        case 'DIVIDER':
            return '---\n\n';
        case 'TWEET':
            return quotedTweet(data.tweetId, fetchTweet);
        default:
            return '';
    }
}

const MONTHS = ['ene', 'feb', 'mar', 'abr', 'may', 'jun', 'jul', 'ago', 'sep', 'oct', 'nov', 'dic'];

function shortDate(createdAt) {
    const d = new Date(createdAt);
    return isNaN(d) ? '' : `${d.getUTCDate()} ${MONTHS[d.getUTCMonth()]} ${d.getUTCFullYear()}`;
}

/** 200x200 instead of the 48px "_normal" X hands out, so it stays sharp on a phone. */
function avatarOf(t) {
    const u = t._raw?.core?.user_results?.result;
    const url = u?.avatar?.image_url || u?.legacy?.profile_image_url_https;
    return url ? url.replace(/_normal(\.\w+)$/, '_200x200$1') : null;
}

/**
 * A quoted tweet as a blockquote card. The header line is what renderers key on:
 *   > ![](avatar) **Name** [@handle](tweet url) · 17 nov 2026
 * then the text, its images ("> ![](url)") and, one level deeper, the tweet it quotes.
 */
function quotedTweet(id, fetchTweet) {
    if (!id) return '';
    let t = null;
    try { t = fetchTweet(id); } catch { t = null; }
    if (!t || !t.text) return `> [Tweet citado](https://x.com/i/status/${id})\n\n`;
    return tweetCard(t, 1) + '\n\n';
}

function tweetCard(t, depth) {
    const q = '> '.repeat(depth);
    const lines = text => text.split('\n').map(l => (q + l).trimEnd()).join('\n');
    const handle = t.author?.username || 'i';
    const name = (t.author?.name || handle).replace(/[*[\]]/g, '');
    const avatar = avatarOf(t);
    const date = shortDate(t.createdAt);
    let header = (avatar ? `![](${avatar}) ` : '') + `**${name}** [@${handle}](https://x.com/${handle}/status/${t.id})`;
    if (date) header += ` · ${date}`;

    let body;
    if (t.article?.title) {
        // A quoted X Article: title plus a short preview, like X's card.
        const rest = t.text.startsWith(t.article.title) ? t.text.slice(t.article.title.length) : t.text;
        let preview = (t.article.previewText || rest.replace(/[#*`>]/g, '').trim().split('\n')[0] || '')
            .replace(/\s+/g, ' ').trim();
        preview = clip(preview, 220);
        if (preview && !/[.!?…]$/.test(preview)) preview += '…'; // X's preview_text is cut mid-sentence
        body = `**${t.article.title.trim()}**` + (preview ? '\n\n' + preview : '') + '\n\nArtículo';
    } else {
        // X shows media and quotes as cards, not as the trailing t.co links in the text.
        body = t.text.trim().replace(/(\s*https:\/\/t\.co\/\w+)+$/, '').trim();
    }
    let md = lines(header) + '\n' + q.trimEnd() + '\n' + lines(body);
    if (!t.article?.title) {
        for (const m of t.media || []) {
            if (m.url) md += '\n' + q.trimEnd() + '\n' + lines(`![](${m.url})`); // videos: poster frame
        }
    }
    if (t.quotedTweet && depth < 2) md += '\n' + q.trimEnd() + '\n' + tweetCard(t.quotedTweet, depth + 1);
    return md;
}

function clip(text, max) {
    if (text.length <= max) return text;
    const cut = text.slice(0, max);
    return cut.slice(0, cut.lastIndexOf(' ') > 0 ? cut.lastIndexOf(' ') : max).trimEnd() + '…';
}

/** Applies BOLD/ITALIC/CODE styles and LINK entities as markdown, at the right offsets. */
function styled(block, entities) {
    const text = block.text || '';
    const ranges = [];
    for (const s of block.inlineStyleRanges || []) {
        const style = String(s.style).toUpperCase();
        const mark = style === 'BOLD' ? '**' : style === 'ITALIC' ? '*' : style === 'CODE' ? '`' : null;
        if (mark) ranges.push({ start: s.offset, end: s.offset + s.length, open: mark, close: mark });
    }
    for (const r of block.entityRanges || []) {
        const e = entities[String(r.key)];
        if (e?.type === 'LINK' && e.data?.url) {
            ranges.push({ start: r.offset, end: r.offset + r.length, open: '[', close: `](${e.data.url})` });
        }
    }
    if (!ranges.length || block.type === 'atomic') return text;

    // Markdown markers can't wrap leading/trailing spaces ("** bold**" doesn't render).
    for (const r of ranges) {
        while (r.start < r.end && /\s/.test(text[r.start])) r.start++;
        while (r.end > r.start && /\s/.test(text[r.end - 1])) r.end--;
    }
    const live = ranges.filter(r => r.end > r.start);
    // Outer ranges open first and close last, so nesting stays valid.
    live.sort((a, b) => a.start - b.start || b.end - a.end);
    let out = '';
    const open = [];
    for (let i = 0; i <= text.length; i++) {
        for (let j = open.length - 1; j >= 0; j--) {
            if (open[j].end === i) { out += open[j].close; open.splice(j, 1); }
        }
        for (const r of live) if (r.start === i) { out += r.open; open.push(r); }
        if (i < text.length) out += text[i];
    }
    return out;
}

module.exports = { parseArticleContent };
