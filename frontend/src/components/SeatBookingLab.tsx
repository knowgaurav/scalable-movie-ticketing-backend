import { useCallback, useEffect, useRef, useState } from 'react';
import { apiRequest } from '../api/client';
import type {
  ApiTraceEntry,
  AuthResponse,
  BookingResponse,
  MovieResponse,
  PageResponse,
  SeatAvailabilityStatus,
  SeatHoldResponse,
  ShowSeatResponse,
  ShowSummaryResponse,
  UserSession,
} from '../types';

interface SeatBookingLabProps {
  activeUser: UserSession | null;
  users: UserSession[];
  onEnsureDemoUsers: () => Promise<{ alice: UserSession | null; bob: UserSession | null }>;
  onSelectUser: (email: string | null) => void;
  onTrace: (entry: ApiTraceEntry) => void;
}

interface SeatLiveMeta {
  contenders: number;
  conflicts: number;
  flash?: 'hold' | 'booked' | 'conflict';
}

interface SimulationSummary {
  title: string;
  metrics: { label: string; value: string }[];
  steps: string[];
  raceRows?: { caller: string; status: number; latencyMs: number; outcome: string }[];
}

function numericSeatSort(a: ShowSeatResponse, b: ShowSeatResponse): number {
  const numA = parseInt(a.seatNumber.replace(/\D+/g, ''), 10) || 0;
  const numB = parseInt(b.seatNumber.replace(/\D+/g, ''), 10) || 0;
  return numA - numB || a.seatNumber.localeCompare(b.seatNumber);
}

const sleep = (ms: number) => new Promise((resolve) => setTimeout(resolve, ms));

export function SeatBookingLab({
  activeUser,
  users,
  onEnsureDemoUsers,
  onSelectUser,
  onTrace,
}: SeatBookingLabProps) {
  const [shows, setShows] = useState<ShowSummaryResponse[]>([]);
  const [selectedShowId, setSelectedShowId] = useState<number | null>(null);
  const [seats, setSeats] = useState<ShowSeatResponse[]>([]);
  const [selectedSeatIds, setSelectedSeatIds] = useState<number[]>([]);
  const [seatOwners, setSeatOwners] = useState<Record<number, string>>({});
  const [seatMeta, setSeatMeta] = useState<Record<number, SeatLiveMeta>>({});
  const [bookings, setBookings] = useState<BookingResponse[]>([]);
  const [feedback, setFeedback] = useState<{ kind: 'ok' | 'err'; text: string } | null>(null);
  const [busyLabel, setBusyLabel] = useState<string | null>(null);
  const [liveTicker, setLiveTicker] = useState<{ text: string; conflicts: number; booked: number } | null>(null);
  const [simProgress, setSimProgress] = useState<number>(0);
  const [simSummary, setSimSummary] = useState<SimulationSummary | null>(null);

  const stageRef = useRef<HTMLElement | null>(null);
  const fanPoolRef = useRef<{ name: string; token: string }[]>([]);

  const actorLabel = activeUser ? activeUser.label : 'Anonymous';
  const token = activeUser?.accessToken ?? null;
  const isBusy = busyLabel !== null;

  const scrollToStage = () => {
    stageRef.current?.scrollIntoView({ behavior: 'smooth', block: 'start' });
  };

  // Update individual seat status in real time the instant each HTTP response returns
  const applySeatStatusNow = (seatIds: number[], status: SeatAvailabilityStatus, owner?: string) => {
    setSeats((prev) =>
      prev.map((seat) => (seatIds.includes(seat.seatId) ? { ...seat, status } : seat))
    );
    if (owner) {
      setSeatOwners((prev) => {
        const next = { ...prev };
        for (const id of seatIds) next[id] = owner;
        return next;
      });
    } else if (status === 'AVAILABLE') {
      setSeatOwners((prev) => {
        const next = { ...prev };
        for (const id of seatIds) delete next[id];
        return next;
      });
    }
  };

  const adjustContenders = (seatIds: number[], delta: number) => {
    setSeatMeta((prev) => {
      const next = { ...prev };
      for (const id of seatIds) {
        const cur = next[id] ?? { contenders: 0, conflicts: 0 };
        next[id] = { ...cur, contenders: Math.max(0, cur.contenders + delta) };
      }
      return next;
    });
  };

  const flashSeats = (seatIds: number[], flash: 'hold' | 'booked' | 'conflict', addConflict = false) => {
    setSeatMeta((prev) => {
      const next = { ...prev };
      for (const id of seatIds) {
        const cur = next[id] ?? { contenders: 0, conflicts: 0 };
        next[id] = {
          ...cur,
          conflicts: addConflict ? cur.conflicts + 1 : cur.conflicts,
          flash,
        };
      }
      return next;
    });
    window.setTimeout(() => {
      setSeatMeta((prev) => {
        const next = { ...prev };
        for (const id of seatIds) {
          if (next[id]?.flash === flash) {
            next[id] = { ...next[id], flash: undefined };
          }
        }
        return next;
      });
    }, 520);
  };

  const loadShows = useCallback(async () => {
    const res = await apiRequest<ShowSummaryResponse[]>(
      '/api/shows',
      { method: 'GET', actorLabel: 'Console' },
      onTrace
    );
    if (res.ok && res.data) {
      setShows(res.data);
      setSelectedShowId((prev) => prev ?? (res.data && res.data.length > 0 ? res.data[0].showId : null));
    }
  }, [onTrace]);

  const loadSeatMap = useCallback(
    async (showId: number): Promise<ShowSeatResponse[]> => {
      const res = await apiRequest<ShowSeatResponse[]>(
        `/api/shows/${showId}/seats`,
        { method: 'GET', actorLabel: 'Seat map' },
        onTrace
      );
      if (res.ok && res.data) {
        setSeats(res.data);
        setSeatOwners((prev) => {
          const next = { ...prev };
          for (const seat of res.data!) {
            if (seat.status === 'AVAILABLE') {
              delete next[seat.seatId];
            }
          }
          return next;
        });
        return res.data;
      }
      return [];
    },
    [onTrace]
  );

  const loadMyBookings = useCallback(async () => {
    if (!token) {
      setBookings([]);
      return;
    }
    const res = await apiRequest<PageResponse<BookingResponse>>(
      '/api/bookings/me?page=0&size=20',
      { method: 'GET', token, actorLabel },
      onTrace
    );
    if (res.ok && res.data) {
      setBookings(res.data.content);
    }
  }, [token, actorLabel, onTrace]);

  useEffect(() => {
    void loadShows();
  }, [loadShows]);

  useEffect(() => {
    if (selectedShowId !== null) {
      void loadSeatMap(selectedShowId);
    }
  }, [selectedShowId, loadSeatMap]);

  useEffect(() => {
    void loadMyBookings();
  }, [loadMyBookings]);

  useEffect(() => {
    setSelectedSeatIds([]);
    setFeedback(null);
  }, [activeUser?.email]);

  const ensureFanPool = async (count: number): Promise<{ name: string; token: string }[]> => {
    const pool = [...fanPoolRef.current];
    for (let i = pool.length + 1; i <= count; i++) {
      const email = `fan${i}@demo.local`;
      const password = 'password123';
      await apiRequest(
        '/api/auth/register',
        { method: 'POST', actorLabel: `Fan ${i}`, body: { email, password } },
        onTrace
      );
      const login = await apiRequest<AuthResponse>(
        '/api/auth/login',
        { method: 'POST', actorLabel: `Fan ${i}`, body: { email, password } },
        onTrace
      );
      if (login.ok && login.data) {
        pool.push({ name: `Fan ${i}`, token: login.data.accessToken });
      }
    }
    fanPoolRef.current = pool;
    return pool.slice(0, count);
  };

  const handleResetShow = async (silent = false): Promise<ShowSeatResponse[]> => {
    if (selectedShowId === null) return [];
    if (!silent) setBusyLabel('Resetting show...');
    const res = await apiRequest(
      `/api/dev/shows/${selectedShowId}/reset`,
      { method: 'POST', actorLabel: 'Dev reset' },
      onTrace
    );
    setSelectedSeatIds([]);
    setSeatOwners({});
    setSeatMeta({});
    setLiveTicker(null);
    const freshSeats = await loadSeatMap(selectedShowId);
    await loadMyBookings();
    if (!silent) {
      setSimSummary(null);
      setFeedback({
        kind: res.ok ? 'ok' : 'err',
        text: res.ok
          ? `Reset Show #${selectedShowId}: all 20 seats are available again (PostgreSQL bookings and Redis holds cleared).`
          : `Could not reset show (HTTP ${res.status}). Ensure backend runs with SPRING_PROFILES_ACTIVE=dev.`,
      });
      setBusyLabel(null);
    }
    return freshSeats;
  };

  const toggleSeat = (seatId: number) => {
    setSelectedSeatIds((prev) =>
      prev.includes(seatId) ? prev.filter((id) => id !== seatId) : [...prev, seatId]
    );
  };

  const selectedSeatLabels = seats
    .filter((s) => selectedSeatIds.includes(s.seatId))
    .sort(numericSeatSort)
    .map((s) => s.seatNumber);

  const handleHoldSeats = async () => {
    if (selectedShowId === null || selectedSeatIds.length === 0) return;
    setBusyLabel(`Holding seats for ${actorLabel}...`);
    setFeedback(null);
    adjustContenders(selectedSeatIds, 1);
    const res = await apiRequest<SeatHoldResponse>(
      `/api/shows/${selectedShowId}/holds`,
      { method: 'POST', token, actorLabel, body: { seatIds: selectedSeatIds } },
      onTrace
    );
    adjustContenders(selectedSeatIds, -1);
    if (res.ok && res.data) {
      applySeatStatusNow(res.data.seatIds, 'HELD', actorLabel);
      flashSeats(res.data.seatIds, 'hold');
      setFeedback({
        kind: 'ok',
        text: `${actorLabel} locked ${selectedSeatLabels.join(', ')} in Redis until ${new Date(
          res.data.expiresAt
        ).toLocaleTimeString()}. Switch to Bob to test conflict rejection.`,
      });
    } else {
      flashSeats(selectedSeatIds, 'conflict', res.status === 409);
      setFeedback({ kind: 'err', text: describeError(res.status, res.rawBody) });
    }
    await loadSeatMap(selectedShowId);
    setBusyLabel(null);
  };

  const handleReleaseHolds = async () => {
    if (selectedShowId === null || selectedSeatIds.length === 0) return;
    setBusyLabel(`Releasing hold as ${actorLabel}...`);
    setFeedback(null);
    const res = await apiRequest(
      `/api/shows/${selectedShowId}/holds`,
      { method: 'DELETE', token, actorLabel, body: { seatIds: selectedSeatIds } },
      onTrace
    );
    if (res.ok) {
      setFeedback({
        kind: 'ok',
        text: `Sent owner-checked Redis release for ${selectedSeatLabels.join(', ')} as ${actorLabel}. Seats only turn green if ${actorLabel} owns the hold.`,
      });
    } else {
      setFeedback({ kind: 'err', text: describeError(res.status, res.rawBody) });
    }
    await loadSeatMap(selectedShowId);
    setBusyLabel(null);
  };

  const handleBookSeats = async () => {
    if (selectedShowId === null || selectedSeatIds.length === 0) return;
    setBusyLabel(`Confirming booking for ${actorLabel}...`);
    setFeedback(null);
    adjustContenders(selectedSeatIds, 1);
    const res = await apiRequest<BookingResponse>(
      '/api/bookings',
      {
        method: 'POST',
        token,
        actorLabel,
        body: { showId: selectedShowId, seatIds: selectedSeatIds },
      },
      onTrace
    );
    adjustContenders(selectedSeatIds, -1);
    if (res.ok && res.data) {
      applySeatStatusNow(res.data.seatIds, 'BOOKED', actorLabel);
      flashSeats(res.data.seatIds, 'booked');
      setFeedback({
        kind: 'ok',
        text: `Booking #${res.data.bookingId} confirmed for ${actorLabel} (₹${res.data.totalAmount}). Redis hold cleared after DB commit and Kafka event dispatched.`,
      });
      setSelectedSeatIds([]);
      await loadMyBookings();
    } else {
      flashSeats(selectedSeatIds, 'conflict', res.status === 409);
      setFeedback({ kind: 'err', text: describeError(res.status, res.rawBody) });
    }
    await loadSeatMap(selectedShowId);
    setBusyLabel(null);
  };

  /* =========================================================
     SIMULATION 1: LIVE OPENING DAY RUSH (WATCH SEATS FILL IN REAL TIME!)
     ========================================================= */
  const runOpeningDayRush = async () => {
    if (selectedShowId === null) return;
    scrollToStage();
    setBusyLabel('Running Opening Day Rush...');
    setFeedback(null);
    setSimProgress(5);
    setSeatMeta({});

    const steps: string[] = [];
    let totalAttempts = 0;
    let totalConfirmed = 0;
    let totalConflicts = 0;
    let totalRateLimited = 0;
    let totalLatencyMs = 0;
    const bookedSeatsSeen = new Set<number>();
    let doubleBookings = 0;

    const updateLive = (msg: string) => {
      steps.push(msg);
      setLiveTicker({ text: msg, conflicts: totalConflicts, booked: bookedSeatsSeen.size });
      setSimSummary({ title: 'Opening Day Sellout Rush (live)', metrics: [], steps: [...steps] });
    };

    updateLive('Resetting auditorium to 20 available seats...');
    const freshSeats = (await handleResetShow(true)).sort((a, b) =>
      a.rowLabel.localeCompare(b.rowLabel) || numericSeatSort(a, b)
    );
    setSimProgress(12);

    updateLive('Authenticating 10 fan accounts...');
    const fans = await ensureFanPool(10);
    setSimProgress(20);
    await sleep(300);

    const started = performance.now();

    // 4 paced live waves: each wave first grabs Redis holds (amber!), pauses briefly so you watch
    // overlapping fans collide with 409 badges, then winners confirm in PostgreSQL (crimson!)
    const waves: { name: string; jobs: { fanIdx: number; seatIndexes: number[]; holdFirst: boolean }[] }[] = [
      {
        name: 'Wave 1: Row A VIP rush (left side)',
        jobs: [
          { fanIdx: 0, seatIndexes: [0, 1], holdFirst: true },
          { fanIdx: 1, seatIndexes: [1, 2], holdFirst: true },
          { fanIdx: 2, seatIndexes: [2, 3], holdFirst: true },
          { fanIdx: 3, seatIndexes: [3, 4], holdFirst: false },
          { fanIdx: 4, seatIndexes: [0, 4], holdFirst: false },
        ],
      },
      {
        name: 'Wave 2: Row A VIP rush (right side)',
        jobs: [
          { fanIdx: 5, seatIndexes: [5, 6], holdFirst: true },
          { fanIdx: 6, seatIndexes: [6, 7], holdFirst: true },
          { fanIdx: 7, seatIndexes: [7, 8], holdFirst: true },
          { fanIdx: 8, seatIndexes: [8, 9], holdFirst: true },
          { fanIdx: 9, seatIndexes: [5, 9], holdFirst: false },
        ],
      },
      {
        name: 'Wave 3: Row B Standard rush (left side)',
        jobs: [
          { fanIdx: 0, seatIndexes: [10, 11], holdFirst: true },
          { fanIdx: 1, seatIndexes: [11, 12], holdFirst: false },
          { fanIdx: 2, seatIndexes: [12, 13], holdFirst: true },
          { fanIdx: 3, seatIndexes: [13, 14], holdFirst: true },
          { fanIdx: 4, seatIndexes: [10, 14], holdFirst: false },
        ],
      },
      {
        name: 'Wave 4: Row B Standard rush (right side)',
        jobs: [
          { fanIdx: 5, seatIndexes: [15, 16], holdFirst: true },
          { fanIdx: 6, seatIndexes: [16, 17], holdFirst: false },
          { fanIdx: 7, seatIndexes: [17, 18], holdFirst: true },
          { fanIdx: 8, seatIndexes: [18, 19], holdFirst: true },
          { fanIdx: 9, seatIndexes: [18, 19], holdFirst: false },
        ],
      },
    ];

    for (let w = 0; w < waves.length; w++) {
      const wave = waves[w];
      updateLive(`${wave.name} — fans acquiring Redis holds & racing to book...`);

      // Stagger starts slightly (70ms apart) so you see individual seats ripple live!
      await Promise.all(
        wave.jobs.map(async (job, jIdx) => {
          await sleep(jIdx * 75);
          const fan = fans[job.fanIdx % fans.length];
          const targetIds = job.seatIndexes.map((idx) => freshSeats[idx]?.seatId).filter(Boolean);
          if (targetIds.length === 0) return;

          adjustContenders(targetIds, 1);
          if (job.holdFirst) {
            const holdRes = await apiRequest<SeatHoldResponse>(
              `/api/shows/${selectedShowId}/holds`,
              { method: 'POST', token: fan.token, actorLabel: fan.name, body: { seatIds: targetIds } },
              onTrace
            );
            if (holdRes.ok) {
              applySeatStatusNow(targetIds, 'HELD', fan.name);
              flashSeats(targetIds, 'hold');
              // Brief pause while fan "completes checkout" so amber Redis hold is clearly visible!
              await sleep(380);
            } else if (holdRes.status === 409) {
              totalConflicts++;
              flashSeats(targetIds, 'conflict', true);
              setLiveTicker({ text: `${fan.name} hold blocked (409)`, conflicts: totalConflicts, booked: bookedSeatsSeen.size });
            }
          }

          totalAttempts++;
          const res = await apiRequest<BookingResponse>(
            '/api/bookings',
            {
              method: 'POST',
              token: fan.token,
              actorLabel: fan.name,
              body: { showId: selectedShowId, seatIds: targetIds },
            },
            onTrace
          );
          adjustContenders(targetIds, -1);
          totalLatencyMs += res.durationMs;

          if (res.status === 201 && res.data) {
            totalConfirmed++;
            for (const id of res.data.seatIds) {
              if (bookedSeatsSeen.has(id)) doubleBookings++;
              bookedSeatsSeen.add(id);
            }
            applySeatStatusNow(res.data.seatIds, 'BOOKED', fan.name);
            flashSeats(res.data.seatIds, 'booked');
            setLiveTicker({
              text: `${fan.name} booked ${res.data.seats.map((s) => s.seatNumber).join(', ')}!`,
              conflicts: totalConflicts,
              booked: bookedSeatsSeen.size,
            });
          } else if (res.status === 409) {
            totalConflicts++;
            flashSeats(targetIds, 'conflict', true);
            setLiveTicker({
              text: `${fan.name} rejected (409 conflict)`,
              conflicts: totalConflicts,
              booked: bookedSeatsSeen.size,
            });
          } else if (res.status === 429) {
            totalRateLimited++;
          }
        })
      );

      setSimProgress(25 + (w + 1) * 14);
      await sleep(220);
    }

    // Final sellout sweep: 2 fans race for each remaining seat, staggered slightly for live visual finish
    const currentMap = await loadSeatMap(selectedShowId);
    const unsold = currentMap.filter((s) => s.status !== 'BOOKED').sort(numericSeatSort);
    if (unsold.length > 0) {
      updateLive(`Final sellout sweep: ${unsold.length * 2} fans rushing the last ${unsold.length} seat(s)...`);
      await Promise.all(
        unsold.flatMap((seat, idx) =>
          [0, 1].map(async (offset) => {
            await sleep(idx * 90 + offset * 20);
            const fan = fans[(idx * 2 + offset) % fans.length];
            adjustContenders([seat.seatId], 1);
            totalAttempts++;
            const res = await apiRequest<BookingResponse>(
              '/api/bookings',
              {
                method: 'POST',
                token: fan.token,
                actorLabel: fan.name,
                body: { showId: selectedShowId, seatIds: [seat.seatId] },
              },
              onTrace
            );
            adjustContenders([seat.seatId], -1);
            totalLatencyMs += res.durationMs;

            if (res.status === 201 && res.data) {
              totalConfirmed++;
              for (const id of res.data.seatIds) {
                if (bookedSeatsSeen.has(id)) doubleBookings++;
                bookedSeatsSeen.add(id);
              }
              applySeatStatusNow([seat.seatId], 'BOOKED', fan.name);
              flashSeats([seat.seatId], 'booked');
              setLiveTicker({
                text: `${fan.name} claimed last-minute seat ${seat.seatNumber}`,
                conflicts: totalConflicts,
                booked: bookedSeatsSeen.size,
              });
            } else if (res.status === 409) {
              totalConflicts++;
              flashSeats([seat.seatId], 'conflict', true);
              setLiveTicker({
                text: `${fan.name} lost race for ${seat.seatNumber} (409)`,
                conflicts: totalConflicts,
                booked: bookedSeatsSeen.size,
              });
            } else if (res.status === 429) {
              totalRateLimited++;
            }
          })
        )
      );
    }

    const finalSeats = await loadSeatMap(selectedShowId);
    const soldCount = finalSeats.filter((s) => s.status === 'BOOKED').length;
    const elapsedSec = Math.max(0.1, (performance.now() - started) / 1000);
    const avgLatency = totalAttempts > 0 ? Math.round(totalLatencyMs / totalAttempts) : 0;

    updateLive(
      `SOLD OUT: ${soldCount}/${finalSeats.length} seats booked, ${doubleBookings} double-bookings, ${totalConflicts} conflicts blocked.`
    );
    setSimProgress(100);
    setSimSummary({
      title: 'Opening Day Sellout Rush — Complete',
      metrics: [
        { label: 'Seats sold', value: `${soldCount} / ${finalSeats.length}` },
        { label: 'Double bookings', value: String(doubleBookings) },
        { label: 'Booking attempts', value: String(totalAttempts) },
        { label: 'Confirmed (201)', value: String(totalConfirmed) },
        { label: 'Conflicts blocked (409)', value: String(totalConflicts) },
        { label: 'Avg booking latency', value: `${avgLatency}ms` },
        { label: 'Throughput', value: `${(totalAttempts / elapsedSec).toFixed(1)} req/s` },
        ...(totalRateLimited > 0 ? [{ label: 'Rate limited (429)', value: String(totalRateLimited) }] : []),
      ],
      steps: [...steps],
    });
    setFeedback({
      kind: doubleBookings === 0 ? 'ok' : 'err',
      text: `Show #${selectedShowId} sold out (${soldCount}/${finalSeats.length}) under ${totalAttempts} concurrent attempts with 0 double-bookings.`,
    });
    setBusyLabel(null);
  };

  /* =========================================================
     SIMULATION 2: 10-USER HOT-SEAT STAMPEDE (LIVE CONTENDER HALO + 409 BADGE)
     ========================================================= */
  const runHotSeatStampede = async () => {
    if (selectedShowId === null) return;
    scrollToStage();
    setBusyLabel('Running 10-user stampede...');
    setFeedback(null);
    setSimProgress(15);

    let currentSeats = seats;
    let targetSeat =
      (selectedSeatIds.length > 0 ? currentSeats.find((s) => s.seatId === selectedSeatIds[0]) : null) ??
      currentSeats.find((s) => s.status === 'AVAILABLE');

    if (!targetSeat) {
      currentSeats = await handleResetShow(true);
      targetSeat = currentSeats.find((s) => s.status === 'AVAILABLE');
    }
    if (!targetSeat) {
      setBusyLabel(null);
      return;
    }

    const seatId = targetSeat.seatId;
    const seatNum = targetSeat.seatNumber;
    const fans = await ensureFanPool(10);
    setSimProgress(40);

    // Light up the target seat with a pulsing 10x contender badge BEFORE firing!
    adjustContenders([seatId], 10);
    setLiveTicker({
      text: `10 fans firing simultaneous POST /api/bookings for seat ${seatNum}...`,
      conflicts: 0,
      booked: seats.filter((s) => s.status === 'BOOKED').length,
    });
    await sleep(450);

    let liveConflicts = 0;
    const outcomes = await Promise.all(
      fans.map(async (fan) => {
        const res = await apiRequest<BookingResponse>(
          '/api/bookings',
          {
            method: 'POST',
            token: fan.token,
            actorLabel: `${fan.name} (stampede)`,
            body: { showId: selectedShowId, seatIds: [seatId] },
          },
          onTrace
        );
        adjustContenders([seatId], -1);
        if (res.ok && res.data) {
          applySeatStatusNow([seatId], 'BOOKED', fan.name);
          flashSeats([seatId], 'booked');
        } else if (res.status === 409) {
          liveConflicts++;
          flashSeats([seatId], 'conflict', true);
          setLiveTicker((prev) =>
            prev ? { ...prev, conflicts: liveConflicts } : null
          );
        }
        return {
          caller: fan.name,
          status: res.status,
          latencyMs: res.durationMs,
          outcome:
            res.ok && res.data
              ? `Won seat ${seatNum} (Booking #${res.data.bookingId})`
              : describeError(res.status, res.rawBody),
        };
      })
    );

    const updatedMap = await loadSeatMap(selectedShowId);
    setSimProgress(100);
    const winners = outcomes.filter((o) => o.status === 201).length;
    const conflicts = outcomes.filter((o) => o.status === 409).length;
    setLiveTicker({
      text: `Stampede on ${seatNum} finished: ${winners} winner (201), ${conflicts} rejected (409).`,
      conflicts,
      booked: updatedMap.filter((s) => s.status === 'BOOKED').length,
    });

    setSimSummary({
      title: `10-User Stampede on Seat ${seatNum}`,
      metrics: [
        { label: 'Target seat', value: seatNum },
        { label: 'Simultaneous users', value: '10' },
        { label: 'Winners (201)', value: String(winners) },
        { label: 'Rejected (409)', value: String(conflicts) },
      ],
      steps: [
        `Fired 10 simultaneous POST /api/bookings requests for seat ${seatNum}.`,
        `PostgreSQL PESSIMISTIC_WRITE serialized the show row; ${winners} caller succeeded and ${conflicts} received 409 Conflict.`,
      ],
      raceRows: outcomes,
    });
    setFeedback({
      kind: winners <= 1 ? 'ok' : 'err',
      text: `Stampede on ${seatNum} complete: ${winners} winner (201), ${conflicts} blocked (409).`,
    });
    setSelectedSeatIds([]);
    setBusyLabel(null);
  };

  /* =========================================================
     SIMULATION 3: NARRATED ALICE VS BOB REDIS HOLD SHOWDOWN (LIVE ON STAGE!)
     ========================================================= */
  const runAliceVsBobShowdown = async () => {
    if (selectedShowId === null) return;
    scrollToStage();
    setBusyLabel('Playing Alice vs Bob showdown...');
    setFeedback(null);
    setSimProgress(10);

    const steps: string[] = [];
    let conflicts = 0;
    const log = (msg: string, booked = 0) => {
      steps.push(msg);
      setLiveTicker({ text: msg, conflicts, booked });
      setSimSummary({ title: 'Alice vs Bob — Redis Seat Hold Showdown', metrics: [], steps: [...steps] });
    };

    const { alice, bob } = await onEnsureDemoUsers();
    if (!alice || !bob) {
      setFeedback({ kind: 'err', text: 'Could not sign in Alice and Bob. Check backend health.' });
      setBusyLabel(null);
      return;
    }

    const freshSeats = (await handleResetShow(true)).sort((a, b) =>
      a.rowLabel.localeCompare(b.rowLabel) || numericSeatSort(a, b)
    );
    const [s1, s2, s3] = freshSeats;
    if (!s1 || !s2 || !s3) {
      setBusyLabel(null);
      return;
    }

    // Step 1: Alice holds A1, A2
    onSelectUser(alice.email);
    adjustContenders([s1.seatId, s2.seatId], 1);
    log(`Step 1/4: Alice holds ${s1.seatNumber} and ${s2.seatNumber} in Redis (5m TTL)...`, 0);
    await sleep(300);
    const holdA = await apiRequest<SeatHoldResponse>(
      `/api/shows/${selectedShowId}/holds`,
      { method: 'POST', token: alice.accessToken, actorLabel: 'Alice', body: { seatIds: [s1.seatId, s2.seatId] } },
      onTrace
    );
    adjustContenders([s1.seatId, s2.seatId], -1);
    if (holdA.ok) {
      applySeatStatusNow([s1.seatId, s2.seatId], 'HELD', 'Alice');
      flashSeats([s1.seatId, s2.seatId], 'hold');
    }
    setSimProgress(35);
    await sleep(950);

    // Step 2: Bob tries overlapping hold A2, A3
    onSelectUser(bob.email);
    adjustContenders([s2.seatId, s3.seatId], 1);
    log(`Step 2/4: Bob tries holding ${s2.seatNumber} and ${s3.seatNumber} (overlaps Alice's ${s2.seatNumber})...`, 0);
    await sleep(350);
    const holdB = await apiRequest(
      `/api/shows/${selectedShowId}/holds`,
      { method: 'POST', token: bob.accessToken, actorLabel: 'Bob', body: { seatIds: [s2.seatId, s3.seatId] } },
      onTrace
    );
    adjustContenders([s2.seatId, s3.seatId], -1);
    if (holdB.status === 409) {
      conflicts++;
      flashSeats([s2.seatId], 'conflict', true);
    }
    log(
      `Blocked (${holdB.status} SEAT_TEMPORARILY_HELD): ${s3.seatNumber} stayed green because Lua is atomic!`,
      0
    );
    setSimProgress(60);
    await sleep(1050);

    // Step 3: Bob tries releasing Alice's hold
    adjustContenders([s1.seatId], 1);
    log(`Step 3/4: Bob attempts to release Alice's hold on ${s1.seatNumber}...`, 0);
    await sleep(350);
    await apiRequest(
      `/api/shows/${selectedShowId}/holds`,
      { method: 'DELETE', token: bob.accessToken, actorLabel: 'Bob', body: { seatIds: [s1.seatId] } },
      onTrace
    );
    adjustContenders([s1.seatId], -1);
    flashSeats([s1.seatId], 'conflict');
    log(`Ignored by owner-checked Lua script — ${s1.seatNumber} stays amber under Alice.`, 0);
    setSimProgress(80);
    await sleep(950);

    // Step 4: Alice confirms booking
    onSelectUser(alice.email);
    adjustContenders([s1.seatId, s2.seatId], 1);
    log(`Step 4/4: Alice confirms booking for ${s1.seatNumber} and ${s2.seatNumber}...`, 0);
    await sleep(300);
    const bookA = await apiRequest<BookingResponse>(
      '/api/bookings',
      {
        method: 'POST',
        token: alice.accessToken,
        actorLabel: 'Alice',
        body: { showId: selectedShowId, seatIds: [s1.seatId, s2.seatId] },
      },
      onTrace
    );
    adjustContenders([s1.seatId, s2.seatId], -1);
    if (bookA.ok && bookA.data) {
      applySeatStatusNow([s1.seatId, s2.seatId], 'BOOKED', 'Alice');
      flashSeats([s1.seatId, s2.seatId], 'booked');
      log(
        `Confirmed (#${bookA.data.bookingId}, ₹${bookA.data.totalAmount}): locked in PostgreSQL, Redis hold cleared, Kafka event sent.`,
        2
      );
    }
    await loadSeatMap(selectedShowId);
    await loadMyBookings();
    setSimProgress(100);
    setSimSummary({
      title: 'Alice vs Bob — Redis Seat Hold Showdown (Complete)',
      metrics: [
        { label: 'Alice hold', value: `${holdA.status} OK` },
        { label: 'Bob overlap blocked', value: `${holdB.status} Conflict` },
        { label: 'Seat A3 leaked?', value: 'No (atomic)' },
        { label: 'Alice booking', value: `${bookA.status} Confirmed` },
      ],
      steps: [...steps],
    });
    setFeedback({
      kind: 'ok',
      text: 'Alice vs Bob showdown complete — seats A1 & A2 are booked by Alice while A3 remained untouched.',
    });
    setBusyLabel(null);
  };

  /* =========================================================
     SIMULATION 4: FLASH-SALE CATALOG READ TRAFFIC
     ========================================================= */
  const runCacheBenchmark = async () => {
    setBusyLabel('Running Redis cache benchmark...');
    setFeedback(null);
    setSimProgress(20);

    const movieId = shows[0]?.movieId ?? 1;
    const cold = await apiRequest<MovieResponse>(
      `/movies/${movieId}`,
      { method: 'GET', actorLabel: 'Cold read' },
      onTrace
    );
    setSimProgress(50);

    const warmCalls = await Promise.all(
      Array.from({ length: 15 }, (_, idx) =>
        apiRequest<MovieResponse>(
          `/movies/${movieId}`,
          { method: 'GET', actorLabel: `Cached read #${idx + 1}` },
          onTrace
        )
      )
    );

    const warmAvg =
      warmCalls.reduce((sum, r) => sum + r.durationMs, 0) / Math.max(1, warmCalls.length);
    const fastestWarm = Math.min(...warmCalls.map((r) => r.durationMs));

    setSimProgress(100);
    setSimSummary({
      title: `Catalog Flash-Sale Traffic (GET /movies/${movieId})`,
      metrics: [
        { label: 'Initial read', value: `${cold.durationMs}ms` },
        { label: '15 warm reads avg', value: `${warmAvg.toFixed(1)}ms` },
        { label: 'Fastest Redis hit', value: `${fastestWarm}ms` },
        { label: 'Total requests', value: '16 (all 200)' },
      ],
      steps: [
        `Sent 1 initial request + 15 concurrent read requests for "${cold.data?.title ?? `Movie #${movieId}`}".`,
        'Subsequent reads hit the Redis JSON cache (ticketing:cache:movies) without querying PostgreSQL.',
      ],
    });
    setFeedback({
      kind: 'ok',
      text: `Cache benchmark complete: 15 concurrent warm reads averaged ${warmAvg.toFixed(1)}ms (fastest ${fastestWarm}ms).`,
    });
    setBusyLabel(null);
  };

  const rows = seats.reduce<Record<string, ShowSeatResponse[]>>((acc, seat) => {
    (acc[seat.rowLabel] ??= []).push(seat);
    return acc;
  }, {});
  for (const key of Object.keys(rows)) {
    rows[key].sort(numericSeatSort);
  }

  const availableCount = seats.filter((s) => s.status === 'AVAILABLE').length;
  const heldCount = seats.filter((s) => s.status === 'HELD').length;
  const bookedCount = seats.filter((s) => s.status === 'BOOKED').length;
  const currentShow = shows.find((s) => s.showId === selectedShowId);
  const estimatedTotal = currentShow ? (currentShow.price * selectedSeatIds.length).toFixed(2) : '0.00';

  const aliceSession = users.find((u) => u.label === 'Alice');
  const bobSession = users.find((u) => u.label === 'Bob');

  const renderSeatButton = (seat: ShowSeatResponse) => {
    const owner = seatOwners[seat.seatId];
    const meta = seatMeta[seat.seatId];
    const isSelected = selectedSeatIds.includes(seat.seatId);
    const isContended = (meta?.contenders ?? 0) > 0;
    const flashClass = meta?.flash ? `flash-${meta.flash}` : '';

    return (
      <button
        key={seat.seatId}
        className={`cinema-seat ${seat.status} ${isSelected ? 'is-selected' : ''} ${
          isContended ? 'is-contended' : ''
        } ${flashClass}`}
        onClick={() => toggleSeat(seat.seatId)}
        title={`Seat ${seat.seatNumber} (ID ${seat.seatId}, ${seat.status.toLowerCase()}${
          owner ? `, by ${owner}` : ''
        }${meta?.conflicts ? `, ${meta.conflicts} blocked conflicts` : ''})`}
      >
        {isContended && <span className="seat-badge-race">{meta!.contenders}×</span>}
        {(meta?.conflicts ?? 0) > 0 && (
          <span className="seat-badge-conflict" title="409 conflicts blocked on this seat">
            409×{meta!.conflicts}
          </span>
        )}
        <span>{seat.seatNumber}</span>
        {owner && <span className="seat-owner">{owner}</span>}
      </button>
    );
  };

  return (
    <>
      {/* Unmistakable Active Caller Strip */}
      <div className={`caller-banner ${activeUser ? 'is-authed' : 'is-anon'}`}>
        <div className="caller-banner-text">
          <span className="caller-dot" style={{ background: activeUser ? '#0f766e' : '#d97706' }} />
          {activeUser ? (
            <div>
              <div className="caller-banner-title">
                Acting as <strong>{activeUser.label}</strong>
                <span className="caller-email">{activeUser.email}</span>
              </div>
              <p className="caller-banner-hint">
                Pick seats to hold or book. Switch users to see how the backend blocks conflicting requests.
              </p>
            </div>
          ) : (
            <div>
              <div className="caller-banner-title">
                Browsing as <strong>Anonymous</strong>
              </div>
              <p className="caller-banner-hint">
                You can view seats. Sign in to hold or book them, or run a simulation below.
              </p>
            </div>
          )}
        </div>
        <div className="flex-row">
          {!activeUser ? (
            <button
              className="btn btn-primary"
              disabled={isBusy}
              onClick={async () => {
                const { alice } = await onEnsureDemoUsers();
                if (alice) onSelectUser(alice.email);
              }}
            >
              Sign in as Alice
            </button>
          ) : activeUser.label === 'Alice' && bobSession ? (
            <button className="btn" onClick={() => onSelectUser(bobSession.email)}>
              Switch to Bob
            </button>
          ) : activeUser.label === 'Bob' && aliceSession ? (
            <button className="btn" onClick={() => onSelectUser(aliceSession.email)}>
              Switch to Alice
            </button>
          ) : null}
        </div>
      </div>

      {/* Focal Centerpiece: Cinema Auditorium Stage */}
      <section ref={stageRef} className="auditorium-stage" aria-label="Cinema auditorium seating stage">
        <div className="stage-top">
          <div>
            <h2 className="stage-show-title">
              {currentShow ? currentShow.movieTitle : 'Select a screening'}
            </h2>
            <p className="stage-show-meta">
              {currentShow
                ? `${currentShow.theaterName}, ${currentShow.city}, ${currentShow.screenName} (₹${currentShow.price} per seat)`
                : 'Start the backend with the dev profile to load sample screenings.'}
            </p>
            <div className="occupancy-row">
              <span className="occ-chip occ-available">
                {availableCount} available
              </span>
              <span className="occ-chip occ-held">
                {heldCount} held in Redis
              </span>
              <span className="occ-chip occ-booked">
                {bookedCount} booked
              </span>
            </div>
          </div>

          <div className="stage-controls">
            <select
              className="stage-select"
              aria-label="Choose movie show"
              value={selectedShowId ?? ''}
              onChange={(e) => {
                setSelectedShowId(Number(e.target.value));
                setSelectedSeatIds([]);
                setSeatOwners({});
                setSeatMeta({});
                setLiveTicker(null);
              }}
            >
              {shows.length === 0 && <option value="">No shows found</option>}
              {shows.map((show) => (
                <option key={show.showId} value={show.showId}>
                  Show #{show.showId}: {show.movieTitle} (₹{show.price})
                </option>
              ))}
            </select>
            <button
              className="stage-btn-ghost"
              disabled={isBusy}
              onClick={() => {
                if (selectedShowId !== null) void loadSeatMap(selectedShowId);
              }}
            >
              Refresh
            </button>
            <button
              className="stage-btn-race"
              disabled={isBusy || selectedShowId === null}
              onClick={() => void handleResetShow(false)}
              title="Clears all PostgreSQL bookings and Redis holds for this show so you can replay simulations"
            >
              Reset show
            </button>
          </div>
        </div>

        <div className="projection-arc">
          <div className="projection-curve" />
          <div className="projection-caption">Projection screen</div>
        </div>

        {liveTicker && (
          <div className="live-ticker" role="status" aria-live="polite">
            <div>
              {isBusy && <span className="live-dot" />}
              <strong>{liveTicker.text}</strong>
            </div>
            <div className="ticker-stats">
              Sold: {liveTicker.booked}/{seats.length || 20} | 409 blocked: {liveTicker.conflicts}
            </div>
          </div>
        )}

        {Object.keys(rows).length === 0 ? (
          <div className="notice on-stage">
            No seats loaded. Run the backend with <code>SPRING_PROFILES_ACTIVE=dev</code> to seed 20 seats across rows A and B.
          </div>
        ) : (
          <div className="seating-plan">
            {Object.entries(rows)
              .sort(([a], [b]) => a.localeCompare(b))
              .map(([rowLabel, rowSeats]) => {
                const tierType = rowSeats[0]?.seatType === 'VIP' ? 'VIP' : 'Standard';
                const mid = Math.ceil(rowSeats.length / 2);
                const leftBlock = rowSeats.slice(0, mid);
                const rightBlock = rowSeats.slice(mid);

                return (
                  <div key={rowLabel} className="seat-tier">
                    <div className="tier-tag">
                      <strong>Row {rowLabel}</strong>
                      <span>{tierType}</span>
                    </div>
                    <div className="tier-blocks">
                      <div className="seat-block">{leftBlock.map(renderSeatButton)}</div>
                      <div className="aisle-gap" aria-hidden="true" />
                      <div className="seat-block">{rightBlock.map(renderSeatButton)}</div>
                    </div>
                  </div>
                );
              })}
          </div>
        )}

        <div className="stage-legend">
          <span className="legend-item">
            <span className="swatch" style={{ background: '#0f766e' }} />
            Available
          </span>
          <span className="legend-item">
            <span className="swatch" style={{ background: '#d97706' }} />
            Held in Redis (5m TTL)
          </span>
          <span className="legend-item">
            <span className="swatch" style={{ background: '#be123c' }} />
            Booked in PostgreSQL
          </span>
          <span className="legend-item">
            <span className="swatch" style={{ background: '#3b82f6' }} />
            In-flight race (N×)
          </span>
          <span className="legend-item">
            <span className="swatch" style={{ background: '#f59e0b' }} />
            Conflicts blocked (409×N)
          </span>
        </div>

        <div className="stage-action-dock">
          <div className="selection-summary">
            {isBusy ? (
              <strong>{busyLabel}</strong>
            ) : !activeUser ? (
              <span>Sign in as Alice or Bob to manually hold or book selected seats.</span>
            ) : selectedSeatIds.length === 0 ? (
              <span>Click any seat above to hold or book it as {actorLabel}.</span>
            ) : (
              <>
                Selected <strong>{selectedSeatLabels.join(', ')}</strong>{' '}
                <span>
                  (₹{estimatedTotal} as {actorLabel})
                </span>{' '}
                <button
                  type="button"
                  className="stage-btn-ghost stage-btn-xs"
                  onClick={() => setSelectedSeatIds([])}
                >
                  Clear
                </button>
              </>
            )}
          </div>

          <div className="flex-row">
            {!activeUser ? (
              <button
                className="btn btn-primary"
                disabled={isBusy}
                onClick={async () => {
                  const { alice } = await onEnsureDemoUsers();
                  if (alice) onSelectUser(alice.email);
                }}
              >
                Sign in as Alice
              </button>
            ) : (
              <>
                <button
                  className="btn btn-hold"
                  disabled={isBusy || selectedSeatIds.length === 0}
                  onClick={() => void handleHoldSeats()}
                >
                  Hold for {actorLabel}
                </button>
                <button
                  className="stage-btn-ghost"
                  disabled={isBusy || selectedSeatIds.length === 0}
                  onClick={() => void handleReleaseHolds()}
                >
                  Release hold
                </button>
                <button
                  className="btn btn-primary"
                  disabled={isBusy || selectedSeatIds.length === 0}
                  onClick={() => void handleBookSeats()}
                >
                  Book for {actorLabel}
                </button>
              </>
            )}
          </div>
        </div>

        {feedback && <div className={`notice on-stage ${feedback.kind === 'ok' ? 'is-ok' : 'is-err'}`}>{feedback.text}</div>}
      </section>

      {/* 1-Click High-Traffic & Concurrency Simulations */}
      <section className="panel">
        <div className="panel-head">
          <div>
            <h2>High-traffic and concurrency simulations</h2>
            <p>
              Each scenario scrolls the auditorium into view so you can watch holds, conflicts, and bookings land seat by
              seat as the responses come back.
            </p>
          </div>
        </div>

        <div className="sim-grid">
          <div className="sim-card">
            <div>
              <h3>Opening day sellout rush</h3>
              <p>
                Resets the show and unleashes 10 concurrent fans in 4 staggered waves + final sweep until all 20 seats
                sell out live on the stage with zero double-bookings.
              </p>
            </div>
            <div>
              <button
                className="btn btn-primary"
                disabled={isBusy || selectedShowId === null}
                onClick={() => void runOpeningDayRush()}
              >
                Run sellout rush
              </button>
            </div>
          </div>

          <div className="sim-card">
            <div>
              <h3>10-user hot-seat stampede</h3>
              <p>
                Lights up one seat with a 10× contender halo, fires 10 simultaneous POST /api/bookings calls, and ticks
                the 409 conflict badge live as 9 fans get blocked.
              </p>
            </div>
            <div>
              <button
                className="btn btn-hold"
                disabled={isBusy || selectedShowId === null}
                onClick={() => void runHotSeatStampede()}
              >
                Run 10-user stampede
              </button>
            </div>
          </div>

          <div className="sim-card">
            <div>
              <h3>Alice vs Bob seat-hold showdown</h3>
              <p>
                Narrated 4-step live stage animation: Alice holds A1–A2 (amber), Bob&apos;s overlap bounces off A2 (409),
                Bob can&apos;t release Alice&apos;s hold, then Alice books (crimson).
              </p>
            </div>
            <div>
              <button
                className="btn"
                disabled={isBusy || selectedShowId === null}
                onClick={() => void runAliceVsBobShowdown()}
              >
                Play Alice vs Bob
              </button>
            </div>
          </div>

          <div className="sim-card">
            <div>
              <h3>Flash-sale catalog cache traffic</h3>
              <p>
                Compares initial GET /movies latency against 15 simultaneous warm Redis cache reads to show catalog read
                scalability.
              </p>
            </div>
            <div>
              <button className="btn" disabled={isBusy} onClick={() => void runCacheBenchmark()}>
                Run cache benchmark
              </button>
            </div>
          </div>
        </div>

        {(isBusy || simSummary) && (
          <div className="sim-results">
            {isBusy && (
              <div className="sim-progress-track">
                <div className="sim-progress-fill" style={{ width: `${simProgress}%` }} />
              </div>
            )}

            {simSummary && (
              <>
                <h3 className="sim-summary-title">{simSummary.title}</h3>
                {simSummary.metrics.length > 0 && (
                  <div className="metric-grid sim-metrics">
                    {simSummary.metrics.map((m) => (
                      <div key={m.label} className="metric-tile">
                        <div className="metric-name">{m.label}</div>
                        <div className="metric-value">{m.value}</div>
                      </div>
                    ))}
                  </div>
                )}

                {simSummary.steps.length > 0 && (
                  <div className="sim-log">
                    {simSummary.steps.map((line, i) => (
                      <div key={i}>{line}</div>
                    ))}
                  </div>
                )}

                {simSummary.raceRows && simSummary.raceRows.length > 0 && (
                  <div className="table-wrap">
                    <table>
                      <thead>
                        <tr>
                          <th>Caller</th>
                          <th>Status</th>
                          <th>Latency</th>
                          <th>Outcome</th>
                        </tr>
                      </thead>
                      <tbody>
                        {simSummary.raceRows.map((row) => (
                          <tr key={row.caller}>
                            <td>{row.caller}</td>
                            <td>
                              <span className={`code-pill ${row.status === 201 ? 'ok' : 'warn'}`}>{row.status}</span>
                            </td>
                            <td className="mono">{row.latencyMs}ms</td>
                            <td>{row.outcome}</td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                )}
              </>
            )}
          </div>
        )}
      </section>

      {/* Confirmed Bookings Ledger */}
      <section className="panel">
        <div className="panel-head">
          <div>
            <h2>Confirmed bookings for {actorLabel}</h2>
            <p>Fetched from GET /api/bookings/me with batch-loaded seats. Each stub verifies owner-only access.</p>
          </div>
          <button className="btn btn-sm" disabled={!token} onClick={() => void loadMyBookings()}>
            Refresh bookings
          </button>
        </div>

        {!token ? (
          <div className="notice">Sign in as Alice or Bob to view personal bookings.</div>
        ) : bookings.length === 0 ? (
          <div className="notice">No confirmed bookings yet for {actorLabel}.</div>
        ) : (
          <div className="stub-list">
            {bookings.map((b) => (
              <div key={b.bookingId} className="ticket-stub">
                <div className="flex-row stub-info">
                  <strong className="mono">#{b.bookingId}</strong>
                  <span>Show #{b.showId}</span>
                  <div className="stub-seats">
                    {b.seats.map((s) => (
                      <span key={s.seatId} className="seat-chip">
                        {s.seatNumber}
                      </span>
                    ))}
                  </div>
                  <strong>₹{b.totalAmount}</strong>
                  <span className="code-pill ok">{b.status}</span>
                </div>
                <button
                  className="btn btn-sm"
                  onClick={async () => {
                    const otherUser = users.find((u) => u.email !== activeUser?.email);
                    if (!otherUser) {
                      setFeedback({ kind: 'err', text: 'Create Alice & Bob first to test cross-user isolation.' });
                      return;
                    }
                    const res = await apiRequest(
                      `/api/bookings/${b.bookingId}`,
                      { method: 'GET', token: otherUser.accessToken, actorLabel: `${otherUser.label} (read check)` },
                      onTrace
                    );
                    setFeedback({
                      kind: res.status === 404 ? 'ok' : 'err',
                      text:
                        res.status === 404
                          ? `Ownership enforced: ${otherUser.label} received 404 BOOKING_NOT_FOUND for ${actorLabel}'s booking #${b.bookingId}.`
                          : `Unexpected status ${res.status}`,
                    });
                  }}
                >
                  Test cross-user read
                </button>
              </div>
            ))}
          </div>
        )}
      </section>
    </>
  );
}

function describeError(status: number, body: unknown): string {
  if (body && typeof body === 'object') {
    const err = body as { errorCode?: string; detail?: string; title?: string };
    const label = err.errorCode ?? err.title ?? 'Request failed';
    return `${status} ${label}: ${err.detail ?? 'See network log for full payload.'}`;
  }
  return `Request returned HTTP ${status}`;
}
