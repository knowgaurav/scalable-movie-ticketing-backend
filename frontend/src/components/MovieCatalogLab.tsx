import { useCallback, useEffect, useState } from 'react';
import { apiRequest } from '../api/client';
import type { ApiTraceEntry, MovieResponse, PageResponse, UserSession } from '../types';

interface MovieCatalogLabProps {
  activeUser: UserSession | null;
  onTrace: (entry: ApiTraceEntry) => void;
}

export function MovieCatalogLab({ activeUser, onTrace }: MovieCatalogLabProps) {
  const [movies, setMovies] = useState<MovieResponse[]>([]);
  const [searchTitle, setSearchTitle] = useState('');
  const [maxPrice, setMaxPrice] = useState('');
  const [title, setTitle] = useState('Dune: Part Two');
  const [genre, setGenre] = useState('Sci-Fi');
  const [language, setLanguage] = useState('English');
  const [durationMinutes, setDurationMinutes] = useState('166');
  const [price, setPrice] = useState('340.00');
  const [notice, setNotice] = useState<{ kind: 'ok' | 'err'; text: string } | null>(null);

  const actorLabel = activeUser ? activeUser.label : 'Anonymous';
  const token = activeUser?.accessToken ?? null;

  const loadAll = useCallback(async () => {
    const res = await apiRequest<PageResponse<MovieResponse>>(
      '/movies?page=0&size=20&sort=price,asc',
      { method: 'GET', actorLabel },
      onTrace
    );
    if (res.ok && res.data) {
      setMovies(res.data.content);
    }
  }, [actorLabel, onTrace]);

  useEffect(() => {
    void loadAll();
  }, [loadAll]);

  const handleSearch = async () => {
    const res = await apiRequest<PageResponse<MovieResponse>>(
      `/movies/search?title=${encodeURIComponent(searchTitle)}`,
      { method: 'GET', actorLabel },
      onTrace
    );
    if (res.ok && res.data) {
      setMovies(res.data.content);
      setNotice({ kind: 'ok', text: `Found ${res.data.totalElements} movie(s) in ${res.durationMs}ms.` });
    } else {
      setNotice({ kind: 'err', text: `Search returned HTTP ${res.status}. Inspect the network log for details.` });
    }
  };

  const handleFilterPrice = async () => {
    const res = await apiRequest<PageResponse<MovieResponse>>(
      `/movies/filter?maxPrice=${encodeURIComponent(maxPrice)}`,
      { method: 'GET', actorLabel },
      onTrace
    );
    if (res.ok && res.data) {
      setMovies(res.data.content);
      setNotice({ kind: 'ok', text: `Found ${res.data.totalElements} movie(s) priced up to ₹${maxPrice} in ${res.durationMs}ms.` });
    } else {
      setNotice({ kind: 'err', text: `Price filter returned HTTP ${res.status}. Inspect the network log for details.` });
    }
  };

  const handleReadSingle = async (movieId: number) => {
    const res = await apiRequest<MovieResponse>(
      `/movies/${movieId}`,
      { method: 'GET', actorLabel: `${actorLabel} (cache read)` },
      onTrace
    );
    if (res.ok && res.data) {
      setNotice({
        kind: 'ok',
        text: `Loaded "${res.data.title}" in ${res.durationMs}ms. Click Read by ID again to compare cached Redis latency.`,
      });
    }
  };

  const handleCreateMovie = async (e: React.FormEvent) => {
    e.preventDefault();
    setNotice(null);
    const res = await apiRequest<MovieResponse>(
      '/movies',
      {
        method: 'POST',
        token,
        actorLabel,
        body: {
          title,
          description: `${title} added from Box Office Console`,
          genre,
          language,
          durationMinutes: Number(durationMinutes),
          price: Number(price),
          releaseDate: '2024-03-01',
        },
      },
      onTrace
    );
    if (res.ok && res.data) {
      setNotice({ kind: 'ok', text: `Added "${res.data.title}" (#${res.data.id}) and evicted the catalog cache.` });
      await loadAll();
    } else {
      setNotice({
        kind: 'err',
        text: `Create returned HTTP ${res.status}. Sign in to create movies, or test invalid fields to inspect 400 violations.`,
      });
    }
  };

  const handleRaisePrice = async (movie: MovieResponse) => {
    const updated = Number((movie.price + 25).toFixed(2));
    const res = await apiRequest<MovieResponse>(
      `/movies/${movie.id}`,
      { method: 'PATCH', token, actorLabel, body: { price: updated } },
      onTrace
    );
    if (res.ok) {
      setNotice({ kind: 'ok', text: `Updated "${movie.title}" to ₹${updated} and refreshed the Redis entry.` });
      await loadAll();
    } else {
      setNotice({ kind: 'err', text: `Price update returned HTTP ${res.status}. Inspect the network log for details.` });
    }
  };

  const handleDelete = async (movie: MovieResponse) => {
    const res = await apiRequest(
      `/movies/${movie.id}`,
      { method: 'DELETE', token, actorLabel },
      onTrace
    );
    if (res.ok) {
      setNotice({ kind: 'ok', text: `Deleted "${movie.title}" (#${movie.id}) and evicted its Redis key.` });
      await loadAll();
    } else {
      setNotice({
        kind: 'err',
        text: `Delete returned HTTP ${res.status}. Movies with scheduled shows return 409 MOVIE_HAS_SHOWS.`,
      });
    }
  };

  return (
    <>
      <section className="panel">
        <div className="panel-head">
          <div>
            <h2>Movie catalog and Redis cache</h2>
            <p>Reads are public and cached in Redis. Writes require a JWT and invalidate cached entries after commit.</p>
          </div>
          <button className="btn btn-sm" onClick={() => void loadAll()}>
            Reload catalog
          </button>
        </div>

        <div className="flex-row panel-toolbar">
          <input
            placeholder="Search title (for example, Incep)"
            value={searchTitle}
            onChange={(e) => setSearchTitle(e.target.value)}
            className="input-wide"
          />
          <button className="btn" onClick={() => void handleSearch()}>
            Search title
          </button>
          <input
            placeholder="Max price (₹)"
            value={maxPrice}
            onChange={(e) => setMaxPrice(e.target.value)}
            className="input-narrow"
          />
          <button className="btn" onClick={() => void handleFilterPrice()}>
            Filter price
          </button>
        </div>

        {notice && <div className={`notice ${notice.kind === 'ok' ? 'is-ok' : 'is-err'}`}>{notice.text}</div>}

        <div className="table-wrap">
        <table>
          <thead>
            <tr>
              <th>ID</th>
              <th>Title</th>
              <th>Genre</th>
              <th>Price</th>
              <th>Actions</th>
            </tr>
          </thead>
          <tbody>
            {movies.map((m) => (
              <tr key={m.id}>
                <td className="mono">#{m.id}</td>
                <td>
                  <strong>{m.title}</strong>
                  <div className="cell-sub">
                    {m.language}, {m.durationMinutes} min
                  </div>
                </td>
                <td>{m.genre}</td>
                <td className="mono">₹{m.price}</td>
                <td>
                  <div className="flex-row tight">
                    <button className="btn btn-sm" onClick={() => void handleReadSingle(m.id)}>
                      Read by ID
                    </button>
                    <button className="btn btn-sm" onClick={() => void handleRaisePrice(m)}>
                      Add ₹25
                    </button>
                    <button className="btn btn-sm btn-danger" onClick={() => void handleDelete(m)}>
                      Delete
                    </button>
                  </div>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
        </div>
      </section>

      <section className="panel">
        <div className="panel-head">
          <div>
            <h2>Add movie</h2>
            <p>Submit while switched to Anonymous to observe 401 ProblemDetails, or clear the title to trigger validation.</p>
          </div>
        </div>
        <form onSubmit={(e) => void handleCreateMovie(e)} className="flex-row">
          <input value={title} onChange={(e) => setTitle(e.target.value)} placeholder="Title" className="input-wide" />
          <input value={genre} onChange={(e) => setGenre(e.target.value)} placeholder="Genre" className="input-narrow" />
          <input value={language} onChange={(e) => setLanguage(e.target.value)} placeholder="Language" className="input-narrow" />
          <input
            type="number"
            value={durationMinutes}
            onChange={(e) => setDurationMinutes(e.target.value)}
            placeholder="Minutes"
            className="input-tiny"
          />
          <input
            type="number"
            step="0.01"
            value={price}
            onChange={(e) => setPrice(e.target.value)}
            placeholder="Price"
            className="input-tiny"
          />
          <button type="submit" className="btn btn-primary">
            Add movie as {actorLabel}
          </button>
        </form>
      </section>
    </>
  );
}
