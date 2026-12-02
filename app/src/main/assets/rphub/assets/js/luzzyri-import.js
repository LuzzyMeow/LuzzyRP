// 从 LuzzyRi 直读导入：角色卡、世界书、聊天记录与记忆。
(function () {
    const FORMAT = 'luzzyrp-snapshot';
    const STORAGE_PREFIX = 'luzzyri_import_';

    const text = value => String(value ?? '');
    const list = value => Array.isArray(value) ? value : [];
    const number = value => Number.isFinite(Number(value)) ? Number(value) : 0;

    const parseSnapshot = raw => {
        if (!raw || typeof raw !== 'string') throw new Error('LuzzyRi 快照为空');
        const snapshot = JSON.parse(raw);
        if (snapshot?.format !== FORMAT) throw new Error('不是 LuzzyRi 快照');
        return snapshot;
    };

    const normalizeEntry = entry => ({
        comment: text(entry?.comment || entry?.name),
        content: text(entry?.content).trim(),
        enabled: entry?.enabled !== false,
        keys: list(entry?.keys).map(text).filter(Boolean),
        useRegex: entry?.useRegex === true,
        constant: entry?.constant === true,
        order: number(entry?.order),
        depth: Number.isFinite(Number(entry?.depth)) ? Number(entry.depth) : 4,
        scanDepth: Number.isFinite(Number(entry?.scanDepth)) ? Number(entry.scanDepth) : null,
        scope: 'character'
    });

    const normalizeMessage = message => {
        const role = text(message?.role);
        if (!['user', 'assistant', 'system'].includes(role)) return null;
        const content = text(message?.content).trim();
        const reasoning = text(message?.reasoning).trim();
        if (!content && !reasoning) return null;
        return {
            role,
            content,
            reasoning,
            createdAt: number(message?.createdAt),
            sourceId: text(message?.id)
        };
    };

    const normalizeMemory = memory => {
        const summary = text(memory?.summary).trim();
        if (!summary) return null;
        return {
            classicMemory: true,
            no: Number.isInteger(memory?.no) ? memory.no : undefined,
            turn: Math.max(1, number(memory?.turn) || 1),
            turnStart: Math.max(1, number(memory?.turnStart) || number(memory?.turn) || 1),
            turnEnd: Math.max(1, number(memory?.turnEnd) || number(memory?.turn) || 1),
            summary,
            enabled: memory?.enabled !== false,
            secondaryCompressed: memory?.secondaryCompressed === true,
            sourceUserIds: list(memory?.sourceUserIds).map(text).filter(Boolean),
            sourceAssistantIds: list(memory?.sourceAssistantIds).map(text).filter(Boolean),
            sourceMemoryIds: list(memory?.sourceMemoryIds).map(text).filter(Boolean),
            sourceUserText: text(memory?.sourceUserText),
            sourceAssistantText: text(memory?.sourceAssistantText),
            embeddingQ: text(memory?.embeddingQ) || undefined,
            embeddingScale: Number(memory?.embeddingScale) || 0,
            embeddingDims: number(memory?.embeddingDims),
            createdAt: number(memory?.createdAt) || Date.now(),
            updatedAt: number(memory?.updatedAt) || Date.now(),
            sourceMemories: []
        };
    };

    const importSnapshot = async (raw, api) => {
        const snapshot = parseSnapshot(raw);
        const imported = {
            characters: 0,
            lorebooks: 0,
            chats: 0,
            memories: 0,
            providers: 0,
            skipped: 0
        };
        for (const character of list(snapshot.characters)) {
            const sourceId = text(character?.sourceId || character?.uuid);
            if (!sourceId) continue;
            const storageKey = `${STORAGE_PREFIX}${sourceId}`;
            const importedKey = await api.getScopedStoredValue('luzzyri_import', sourceId);
            const worldInfo = list(character?.worldInfo)
                .map(normalizeEntry)
                .filter(entry => entry.content);
            const chats = list(character?.chats).map(chat => {
                const messages = list(chat?.messages)
                    .map(normalizeMessage)
                    .filter(Boolean);
                const memories = list(chat?.memories)
                    .map(normalizeMemory)
                    .filter(Boolean);
                return {
                    branchId: text(chat?.branchId) || 'main',
                    name: text(chat?.name) || '主线',
                    parentId: text(chat?.parentId),
                    createdAt: number(chat?.createdAt) || Date.now(),
                    messages,
                    memories
                };
            }).filter(chat => chat.messages.length || chat.memories.length);

            const created = await api.importCharacter({
                sourceId,
                name: text(character?.name) || 'LuzzyRi 角色',
                description: text(character?.description),
                personality: text(character?.personality),
                firstMessage: text(character?.firstMessage),
                creatorNotes: text(character?.creatorNotes),
                avatar: text(character?.avatar),
                createdAt: number(character?.createdAt) || Date.now(),
                worldInfo,
                chats,
                existingUuid: text(importedKey?.uuid)
            });
            if (!created) continue;
            await api.setScopedStoredValue('luzzyri_import', sourceId, {
                importedAt: Date.now(),
                uuid: created.uuid,
                storageKey
            });
            imported.characters += importedKey ? 0 : 1;
            if (importedKey) imported.skipped += 1;
            imported.lorebooks += worldInfo.length ? 1 : 0;
            imported.chats += chats.length;
            imported.memories += chats.reduce((total, chat) => total + chat.memories.length, 0);
        }
        if (typeof api.importProviders === 'function') {
            imported.providers = await api.importProviders(list(snapshot.providers));
        }
        return imported;
    };

    window.RPHubLuzzyRiImport = Object.freeze({
        parseSnapshot,
        importSnapshot
    });
})();
