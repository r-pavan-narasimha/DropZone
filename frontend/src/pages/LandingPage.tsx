import { Link } from 'react-router-dom';
import { Icon, Plane } from '../components/Icon';
export function LandingPage() {
  return (
    <main className="hero">
      <div className="headline">
        <span className="flight" aria-hidden="true">
          <svg viewBox="0 0 178 104" fill="none">
            <path
              d="M3 97C52 100 96 51 65 43C34 35 44 112 137 31"
              stroke="currentColor"
              strokeDasharray="5 7"
              strokeWidth="2.1"
              strokeLinecap="round"
            />
          </svg>
          <Plane />
        </span>
        <h1>
          Share now.
          <br />
          <em>Disappear later.</em>
        </h1>
      </div>
      <p className="intro">
        Create a temporary room for up to 10 people.
        <br />
        No accounts. Just a five-letter code.
      </p>
      <div className="hero-actions">
        <Link className="btn primary" to="/create">
          <Icon name="add" size={22} />
          Create room
        </Link>
        <Link className="btn secondary" to="/join">
          <Icon name="enter" size={21} />
          Join room
        </Link>
      </div>
      <p className="privacy">
        <Icon name="clock" size={16} />
        Room access ends automatically within 24 hours.
      </p>
    </main>
  );
}
