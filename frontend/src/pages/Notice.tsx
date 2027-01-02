import { Link } from 'react-router-dom';
import { Icon, type IconName } from '../components/Icon';

export function Notice({
  title,
  message,
  action = 'Back home',
  to = '/',
  icon = 'help',
  retry,
}: {
  title: string;
  message: string;
  action?: string;
  to?: string;
  icon?: IconName;
  retry?: () => void;
}) {
  return (
    <main className="center">
      <section className="panel notice text-center">
        <div className="tile mx-auto">
          <Icon name={icon} size={26} />
        </div>
        <h1>{title}</h1>
        <p>{message}</p>
        {retry ? (
          <button className="btn primary mt-6" onClick={retry}>
            Try again
          </button>
        ) : (
          <Link to={to} className="btn primary mt-6">
            {action}
            <Icon name="arrow" />
          </Link>
        )}
      </section>
    </main>
  );
}
