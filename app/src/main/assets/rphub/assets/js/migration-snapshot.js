// LuzzyRi 自动交接：把 RP-Hub 当前数据写成可直接扫描的 JSON。
(function () {
    const FORMAT = 'luzzyrp-snapshot';
    const VERSION = 1;
    const WRITE_DELAY = 2500;

    let provider = null;
    let timer = null;
    let writing = null;
    let lastSignature = '';
    let lastWriteAt = 0;

    const clone = value => {
        if (value === undefined) return null;
        try {
            return JSON.parse(JSON.stringify(value));
        } catch (_) {
            return null;
        }
    };

    const text = value => String(value ?? '');
    const list = value => Array.isArray(value) ? value : [];
    const number = value => Number.isFinite(Number(value)) ? Number(value) : 0;

    const worldEntries = items => list(items).map((entry, index) => {
        const content = text(entry?.content).trim();
        if (!content) return null;
        return {
            index,
            comment: text(entry?.comment || entry?.name),
            content,
            enabled: entry?.enabled !== false,
            keys: list(entry?.keys).map(text).filter(Boolean),
            useRegex: entry?.useRegex === true,
            constant: entry?.constant === true,
            order: number(entry?.order),
            depth: Number.isFinite(Number(entry?.depth)) ? Number(entry.depth) : 4,
            scanDepth: Number.isFinite(Number(entry?.scanDepth)) ? Number(entry.scanDepth) : null,
            probability: Number.isFinite(Number(entry?.probability)) ? Number(entry.probability) : 100,
            useProbability: entry?.useProbability !== false,
        };
    }).filter(Boolean);

    const buildSnapshot = async () => {
        if (!provider) return null;
        const data = await provider();
        if (!data) return null;
        const characters = list(data.characters).map(character => {
            const uuid = text(character?.uuid);
            if (!uuid) return null;
            const chats = list(character.chats).map(chat => ({
                branchId: text(chat.branchId) || 'main',
                name: text(chat.name),
                parentId: text(chat.parentId),
                createdAt: number(chat.createdAt),
                messages: clone(chat.messages) || [],
                memories: clone(chat.memories) || [],
            }));
            if (!chats.length) {
                chats.push({
                    branchId: 'main',
                    name: '主线',
                    parentId: '',
                    createdAt: number(character.createdAt),
                    messages: clone(character.messages) || [],
                    memories: clone(character.memories) || [],
                });
            }
            return {
                uuid,
                name: text(character.name),
                description: text(character.description),
                personality: text(character.personality),
                firstMessage: text(character.firstMessage),
                creatorNotes: text(character.creatorNotes),
                avatar: text(character.avatar),
                createdAt: number(character.createdAt),
                worldInfo: worldEntries(character.worldInfo),
                chats,
            };
        }).filter(Boolean);
        return {
            format: FORMAT,
            version: VERSION,
            exportedAt: Date.now(),
            user: clone(data.user),
            settings: clone(data.settings),
            memorySettings: clone(data.memorySettings),
            providers: clone(data.providers) || [],
            globalWorldInfo: worldEntries(data.globalWorldInfo),
            characters,
        };
    };

    const signatureOf = snapshot => [
        snapshot.characters.length,
        snapshot.characters.reduce((total, item) => total
            + item.chats.reduce((sum, chat) => sum + chat.messages.length + chat.memories.length, 0), 0),
        snapshot.characters.reduce((total, item) => total + item.worldInfo.length, 0),
    ].join(':');

    const publish = async (force = false) => {
        const bridge = window.LuzzyMigrationNative;
        if (!bridge || typeof bridge.writeSnapshot !== 'function') return false;
        if (writing) return writing;
        const snapshot = await buildSnapshot();
        if (!snapshot) return false;
        const signature = signatureOf(snapshot);
        if (!force && signature === lastSignature && Date.now() - lastWriteAt < 60000) return true;
        writing = (async () => {
            try {
                const result = JSON.parse(bridge.writeSnapshot(JSON.stringify(snapshot)) || '{}');
                if (!result.ok) throw new Error(result.error || 'snapshot_failed');
                lastSignature = signature;
                lastWriteAt = Date.now();
                return true;
            } catch (error) {
                console.warn('LuzzyRi snapshot failed:', error);
                return false;
            } finally {
                writing = null;
            }
        })();
        return writing;
    };

    const schedule = () => {
        if (timer) clearTimeout(timer);
        timer = setTimeout(() => {
            timer = null;
            publish(false);
        }, WRITE_DELAY);
    };

    window.RPHubMigrationSnapshot = Object.freeze({
        buildSnapshot,
        publish,
        register: fn => {
            provider = typeof fn === 'function' ? fn : null;
            if (provider) schedule();
        },
        schedule,
    });
})();
