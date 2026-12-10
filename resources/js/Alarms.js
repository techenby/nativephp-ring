/**
 * Alarms for NativePHP Mobile.
 *
 * @example
 * import { Alarms, Events } from '@techenby/nativephp-alarms';
 *
 * await Alarms.timer('pasta', 600, { title: 'Pasta is ready', repeatLabel: '+1 min', repeatSeconds: 60 });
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
    const result = await bridgeCall('Alarms.Schedule', payload(id, firesAt, options));

    return result?.scheduled === true;
}

export const Alarms = {
    /** Ring `seconds` from now. Resolves to false when the device can't ring it. */
    timer: (id, seconds, options = {}) => schedule(id, new Date(Date.now() + seconds * 1000), options),
    /** Ring at a Date. Resolves to false when the device can't ring it. */
    at: (id, date, options = {}) => schedule(id, date, options),
    status: () => bridgeCall('Alarms.Status'),
    requestPermission: () => bridgeCall('Alarms.RequestPermission'),
    cancel: (id) => bridgeCall('Alarms.Cancel', { id }),
    cancelAll: () => bridgeCall('Alarms.CancelAll'),
    scheduled: async () => (await bridgeCall('Alarms.Scheduled'))?.alarms ?? [],
};

export const Events = {
    AlarmStopped: 'Techenby\\Alarms\\Events\\AlarmStopped',
    AlarmRepeated: 'Techenby\\Alarms\\Events\\AlarmRepeated',
    PermissionChanged: 'Techenby\\Alarms\\Events\\PermissionChanged',
};

export default Alarms;
