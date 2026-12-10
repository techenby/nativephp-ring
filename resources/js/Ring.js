/**
 * Ring: alarms and timers for NativePHP Mobile.
 *
 * @example
 * import { Ring, Events } from '@techenby/nativephp-ring';
 *
 * await Ring.timer('pasta', 600, { title: 'Pasta is ready', repeatLabel: '+1 min', repeatSeconds: 60 });
 */

const baseUrl = '/_native/api/call';

async function bridgeCall(method, params = {}) {
    const response = await fetch(baseUrl, {
        method: 'POST',
        headers: {
            'Content-Type': 'application/json',
            'X-CSRF-TOKEN': document.querySelector('meta[name="csrf-token"]')?.content || '',
        },
        body: JSON.stringify({ method, params }),
    });

    const result = await response.json();

    if (result.status === 'error') {
        throw new Error(result.message || 'Native call failed');
    }

    const nativeResponse = result.data;

    return nativeResponse && nativeResponse.data !== undefined ? nativeResponse.data : nativeResponse;
}

function payload(id, firesAt, options = {}) {
    return {
        id,
        firesAt: Math.floor(firesAt.getTime() / 1000),
        title: options.title ?? 'Alarm',
        stopLabel: options.stopLabel ?? 'Stop',
        repeatLabel: options.repeatLabel ?? null,
        repeatSeconds: options.repeatSeconds ?? null,
        url: options.url ?? null,
        tint: options.tint ?? null,
    };
}

async function schedule(id, firesAt, options = {}) {
    const result = await bridgeCall('Ring.Schedule', payload(id, firesAt, options));

    return result?.scheduled === true;
}

export const Ring = {
    /** Ring `seconds` from now. Resolves to false when the device can't ring it. */
    timer: (id, seconds, options = {}) => schedule(id, new Date(Date.now() + seconds * 1000), options),
    /** Ring at a Date. Resolves to false when the device can't ring it. */
    at: (id, date, options = {}) => schedule(id, date, options),
    status: () => bridgeCall('Ring.Status'),
    requestPermission: () => bridgeCall('Ring.RequestPermission'),
    cancel: (id) => bridgeCall('Ring.Cancel', { id }),
    cancelAll: () => bridgeCall('Ring.CancelAll'),
    scheduled: async () => (await bridgeCall('Ring.Scheduled'))?.alarms ?? [],
};

export const Events = {
    AlarmStopped: 'Techenby\\Ring\\Events\\AlarmStopped',
    AlarmRepeated: 'Techenby\\Ring\\Events\\AlarmRepeated',
    PermissionChanged: 'Techenby\\Ring\\Events\\PermissionChanged',
};

export default Ring;
