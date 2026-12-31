export interface PageResponse<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  last: boolean;
}

export interface MovieResponse {
  id: number;
  title: string;
  description: string | null;
  genre: string;
  language: string;
  durationMinutes: number;
  price: number;
  releaseDate: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface ShowSummaryResponse {
  showId: number;
  movieId: number;
  movieTitle: string;
  screenId: number;
  screenName: string;
  theaterName: string;
  city: string;
  showTime: string;
  price: number;
}

export type SeatAvailabilityStatus = 'AVAILABLE' | 'HELD' | 'BOOKED';

export interface ShowSeatResponse {
  seatId: number;
  rowLabel: string;
  seatNumber: string;
  seatType: 'REGULAR' | 'PREMIUM' | 'VIP';
  status: SeatAvailabilityStatus;
}

export interface SeatHoldResponse {
  showId: number;
  seatIds: number[];
  expiresAt: string;
}

export interface BookedSeatResponse {
  seatId: number;
  rowLabel: string;
  seatNumber: string;
  seatType: string;
}

export interface BookingResponse {
  bookingId: number;
  showId: number;
  seatIds: number[];
  seats: BookedSeatResponse[];
  totalAmount: number;
  status: string;
  bookedAt: string;
}

export interface AuthResponse {
  accessToken: string;
  tokenType: string;
  expiresInMs: number;
}

export interface UserSession {
  label: string;
  email: string;
  accessToken: string;
}

export interface ApiTraceEntry {
  id: string;
  timestamp: string;
  actor: string;
  method: string;
  url: string;
  status: number;
  durationMs: number;
  requestBody?: unknown;
  responseBody?: unknown;
  headers: {
    requestId?: string | null;
    rateLimitLimit?: string | null;
    rateLimitRemaining?: string | null;
    retryAfter?: string | null;
    location?: string | null;
    contentType?: string | null;
  };
}
