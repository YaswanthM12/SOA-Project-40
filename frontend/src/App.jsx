import { useEffect, useState } from 'react'
import {
  BrowserRouter,
  Link,
  Navigate,
  Route,
  Routes,
  useNavigate,
} from 'react-router-dom'
import './App.css'

const modules = [
  {
    number: '01',
    title: 'Vehicles',
    description: 'Keep vehicle availability and fleet details in view.',
    label: 'Vehicle service',
    id: 'vehicles',
  },
  {
    number: '02',
    title: 'Trips',
    description: 'Coordinate dispatch and follow trip lifecycles.',
    label: 'Trip service',
    id: 'trips',
  },
  {
    number: '03',
    title: 'Maintenance',
    description: 'Track work orders and keep vehicles road-ready.',
    label: 'Maintenance service',
    id: 'maintenance',
  },
]

async function requestAuth(path, credentials) {
  let response
  try {
    response = await fetch(path, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(credentials),
    })
  } catch {
    return { error: 'Cannot reach the API Gateway. Start the backend services and try again.' }
  }

  let responseBody
  try {
    responseBody = await response.text()
  } catch {
    return { error: 'Could not read the authentication response. Please try again.' }
  }

  if (!response.ok) {
    if (response.status === 401) {
      return { error: 'The username or password is incorrect.' }
    }
    if (response.status === 409) {
      return { error: 'That username already exists. Try signing in instead.' }
    }
    return {
      error: `Could not ${path === '/auth/register' ? 'create your account' : 'sign in'} (HTTP ${response.status}). Please try again.`,
    }
  }

  let result
  try {
    result = JSON.parse(responseBody)
  } catch {
    return { error: 'The authentication service returned an invalid response.' }
  }

  if (
    !result
    || typeof result !== 'object'
    || typeof result.token !== 'string'
    || !result.token
    || typeof result.username !== 'string'
    || typeof result.role !== 'string'
  ) {
    return { error: 'The authentication service returned incomplete account details.' }
  }

  return {
    data: {
      token: result.token,
      username: result.username,
      role: result.role,
    },
  }
}

function PasswordField({ autoComplete, id, label, name, onChange, placeholder, value }) {
  const [visible, setVisible] = useState(false)

  return (
    <>
      <label htmlFor={id}>{label}</label>
      <div className="password-field">
        <input
          autoComplete={autoComplete}
          className="login-input"
          id={id}
          name={name}
          onChange={onChange}
          placeholder={placeholder}
          required
          type={visible ? 'text' : 'password'}
          value={value}
        />
        <button
          aria-label={`${visible ? 'Hide' : 'Show'} ${label.toLowerCase()}`}
          aria-pressed={visible}
          className="password-toggle"
          onClick={() => setVisible((current) => !current)}
          type="button"
        >
          {visible ? 'Hide' : 'Show'}
        </button>
      </div>
    </>
  )
}

const serviceResources = [
  { key: 'vehicles', title: 'Vehicles', path: '/vehicles' },
  { key: 'trips', title: 'Trips', path: '/trips' },
  { key: 'maintenance', title: 'Maintenance', path: '/maintenance' },
]

const adminResources = [
  ...serviceResources,
  { key: 'users', title: 'Accounts', path: '/auth/users' },
]

const customerResources = [
  { key: 'vehicles', title: 'Vehicles', path: '/vehicles?status=AVAILABLE' },
  { key: 'trips', title: 'Trips', path: '/trips' },
]

async function loadCollection(resource, token, signal) {
  const response = await fetch(resource.path, {
    headers: { Authorization: `Bearer ${token}` },
    signal,
  })

  if (!response.ok) {
    if (response.status === 401) {
      throw new Error('Your session is invalid. Sign out and sign in again.')
    }
    if (response.status === 403) {
      throw new Error('Your account is not allowed to view this data.')
    }
    if (response.status === 404 && resource.key === 'users') {
      throw new Error('Account management is not available in the running Auth Service. Restart it with the latest code, then refresh.')
    }
    throw new Error(`Request failed (HTTP ${response.status}).`)
  }

  let result
  try {
    result = await response.json()
  } catch {
    throw new Error('The service returned an invalid response.')
  }

  if (!Array.isArray(result)) {
    throw new Error('The service returned an unexpected data format.')
  }

  return result
}

function StatusBadge({ value }) {
  return <span className="data-status">{String(value || 'Unknown').replaceAll('_', ' ')}</span>
}

function formatDate(value) {
  if (!value) {
    return '—'
  }

  const date = new Date(value)
  return Number.isNaN(date.getTime())
    ? String(value)
    : new Intl.DateTimeFormat(undefined, { dateStyle: 'medium' }).format(date)
}

function DataPanel({ columns, error, isLoading, items, title }) {
  return (
    <section className="data-panel">
      <div className="data-panel-heading">
        <h2>{title}</h2>
        <span>{isLoading ? 'Loading' : error ? 'Unavailable' : `${items.length} records`}</span>
      </div>

      {isLoading ? (
        <p className="panel-message">Loading {title.toLowerCase()}…</p>
      ) : error ? (
        <p className="panel-message panel-error" role="alert">{error}</p>
      ) : items.length === 0 ? (
        <p className="panel-message">No {title.toLowerCase()} found.</p>
      ) : (
        <div className="data-table-wrap">
          <table className="data-table">
            <thead>
              <tr>
                {columns.map((column) => <th key={column.label} scope="col">{column.label}</th>)}
              </tr>
            </thead>
            <tbody>
              {items.map((item, index) => (
                <tr key={item.id ?? index}>
                  {columns.map((column) => (
                    <td key={column.label}>{column.render(item)}</td>
                  ))}
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </section>
  )
}

async function sendApiAction(path, token, payload, method = 'POST') {
  let response
  try {
    const request = {
      method,
      headers: { Authorization: `Bearer ${token}` },
    }
    if (payload !== undefined) {
      request.headers['Content-Type'] = 'application/json'
      request.body = JSON.stringify(payload)
    }
    response = await fetch(path, request)
  } catch {
    return { error: 'Could not reach the API. Check that the backend services are running.' }
  }

  if (response.ok) {
    return { error: '' }
  }

  if (response.status === 401) {
    return { error: 'Your session is invalid. Sign out and sign in again.' }
  }
  if (response.status === 403) {
    return { error: 'Your account is not allowed to perform this action.' }
  }

  let responseMessage = ''
  try {
    responseMessage = (await response.text()).trim()
  } catch {
    responseMessage = ''
  }

  return {
    error: responseMessage || `Request failed (HTTP ${response.status}).`,
  }
}

function CustomerTripRequest({ isLoading, onCreated, token, vehicles }) {
  const [vehicleId, setVehicleId] = useState('')
  const [origin, setOrigin] = useState('')
  const [destination, setDestination] = useState('')
  const [isSubmitting, setIsSubmitting] = useState(false)
  const [error, setError] = useState('')
  const [success, setSuccess] = useState('')

  async function handleSubmit(event) {
    event.preventDefault()
    setError('')
    setSuccess('')
    setIsSubmitting(true)

    const result = await sendApiAction('/trips/request', token, {
      vehicleId: Number(vehicleId),
      origin: origin.trim(),
      destination: destination.trim(),
    })

    if (result.error) {
      setError(result.error)
      setIsSubmitting(false)
      return
    }

    setVehicleId('')
    setOrigin('')
    setDestination('')
    setSuccess('Trip request sent. A dispatcher will review it.')
    setIsSubmitting(false)
    onCreated()
  }

  return (
    <section className="customer-trip-request" aria-labelledby="request-trip-title">
      <div className="customer-trip-heading">
        <div>
          <p className="eyebrow">NEW REQUEST</p>
          <h2 id="request-trip-title">Book a trip</h2>
        </div>
        <p>Choose an available vehicle. A dispatcher will assign a driver.</p>
      </div>

      <form className="request-form" onSubmit={handleSubmit}>
        <label>
          Available vehicle
          <select
            disabled={isLoading || Boolean(vehicles.error) || vehicles.items.length === 0}
            onChange={(event) => setVehicleId(event.target.value)}
            required
            value={vehicleId}
          >
            <option value="">Select a vehicle</option>
            {vehicles.items.map((vehicle) => (
              <option key={vehicle.id} value={vehicle.id}>
                {vehicle.registrationNumber} · {vehicle.type || 'Vehicle'} · {vehicle.location || 'Location unavailable'}
              </option>
            ))}
          </select>
        </label>
        <label>
          Origin
          <input
            onChange={(event) => setOrigin(event.target.value)}
            placeholder="Pickup city or address"
            required
            value={origin}
          />
        </label>
        <label>
          Destination
          <input
            onChange={(event) => setDestination(event.target.value)}
            placeholder="Destination city or address"
            required
            value={destination}
          />
        </label>
        <button
          className="request-submit"
          disabled={isSubmitting || isLoading || Boolean(vehicles.error) || vehicles.items.length === 0}
          type="submit"
        >
          {isSubmitting ? 'Sending…' : 'Request trip'}
        </button>
      </form>

      {vehicles.error ? (
        <p className="request-feedback panel-error" role="alert">{vehicles.error}</p>
      ) : !isLoading && vehicles.items.length === 0 ? (
        <p className="request-feedback">No vehicles are currently available.</p>
      ) : null}
      {error && <p className="request-feedback panel-error" role="alert">{error}</p>}
      {success && <p className="request-feedback request-success" role="status">{success}</p>}
    </section>
  )
}

function AcceptTripControl({ onAccepted, token, trip }) {
  const [driverId, setDriverId] = useState('')
  const [isSubmitting, setIsSubmitting] = useState(false)
  const [error, setError] = useState('')

  async function handleSubmit(event) {
    event.preventDefault()
    const normalizedDriverId = driverId.trim()
    if (!normalizedDriverId) {
      setError('Enter a driver ID to accept this request.')
      return
    }

    setError('')
    setIsSubmitting(true)
    const result = await sendApiAction(
      `/trips/${trip.id}/accept`,
      token,
      { driverId: normalizedDriverId },
      'PATCH',
    )
    if (result.error) {
      setError(result.error)
      setIsSubmitting(false)
      return
    }

    setIsSubmitting(false)
    onAccepted()
  }

  if (trip.tripStatus !== 'REQUESTED') {
    return <span className="action-placeholder">—</span>
  }

  return (
    <form className="accept-trip-form" onSubmit={handleSubmit}>
      <input
        aria-label={`Driver ID for trip ${trip.id}`}
        onChange={(event) => setDriverId(event.target.value)}
        placeholder="Driver ID"
        required
        value={driverId}
      />
      <button disabled={isSubmitting} type="submit">
        {isSubmitting ? 'Accepting…' : 'Accept'}
      </button>
      {error && <span className="accept-error" role="alert">{error}</span>}
    </form>
  )
}

const assignableRoles = [
  { value: 'USER', label: 'User' },
  { value: 'DISPATCHER', label: 'Dispatcher' },
  { value: 'ADMIN', label: 'Admin' },
]

function AccountRoleControl({ onUpdated, token, user }) {
  const [role, setRole] = useState(user.role)
  const [isSubmitting, setIsSubmitting] = useState(false)
  const [error, setError] = useState('')
  const [success, setSuccess] = useState('')

  async function handleSubmit(event) {
    event.preventDefault()
    setError('')
    setSuccess('')
    setIsSubmitting(true)

    const result = await sendApiAction(
      `/auth/users/${user.id}/role`,
      token,
      { role },
      'PATCH',
    )
    if (result.error) {
      setError(result.error)
      setIsSubmitting(false)
      return
    }

    setSuccess('Role updated. New permissions apply at next sign-in; existing tokens remain valid until they expire.')
    setIsSubmitting(false)
    onUpdated({ ...user, role })
  }

  return (
    <form className="account-role-form" onSubmit={handleSubmit}>
      <div className="account-role-controls">
        <select
          aria-label={`Role for ${user.username}`}
          onChange={(event) => setRole(event.target.value)}
          value={role}
        >
          {user.role === 'CUSTOMER' && <option value="CUSTOMER">Customer (legacy)</option>}
          {assignableRoles.map((option) => (
            <option key={option.value} value={option.value}>{option.label}</option>
          ))}
        </select>
        <button disabled={isSubmitting || role === user.role} type="submit">
          {isSubmitting ? 'Saving…' : 'Save'}
        </button>
      </div>
      {error && <span className="account-role-feedback accept-error" role="alert">{error}</span>}
      {success && <span className="account-role-feedback" role="status">{success}</span>}
    </form>
  )
}

function AccountDeleteControl({ currentUsername, onDeleted, token, user }) {
  const [isSubmitting, setIsSubmitting] = useState(false)
  const [error, setError] = useState('')

  async function handleDelete() {
    setError('')
    if (!window.confirm(`Permanently delete "${user.username}"? Existing trip history will be retained.`)) {
      return
    }

    setIsSubmitting(true)
    const result = await sendApiAction(`/auth/users/${user.id}`, token, undefined, 'DELETE')
    if (result.error) {
      setError(result.error)
      setIsSubmitting(false)
      return
    }

    onDeleted(user.id)
  }

  const isCurrentAccount = user.username === currentUsername

  return (
    <div className="account-delete-control">
      <button
        className="account-delete-button"
        disabled={isSubmitting || isCurrentAccount}
        onClick={handleDelete}
        type="button"
      >
        {isSubmitting ? 'Deleting…' : 'Delete'}
      </button>
      {isCurrentAccount && <span>Current account</span>}
      {error && <span className="account-role-feedback accept-error" role="alert">{error}</span>}
    </div>
  )
}

function FleetDashboard({ currentUsername, role, token }) {
  const [collections, setCollections] = useState({})
  const [isLoading, setIsLoading] = useState(true)
  const [refreshKey, setRefreshKey] = useState(0)
  const isCustomer = role === 'USER' || role === 'CUSTOMER'
  const isDispatcher = role === 'DISPATCHER' || role === 'ADMIN'
  const isAdmin = role === 'ADMIN'
  const resources = isCustomer ? customerResources : isAdmin ? adminResources : serviceResources

  useEffect(() => {
    const controller = new AbortController()
    setIsLoading(true)

    Promise.all(resources.map(async (resource) => {
      try {
        const items = await loadCollection(resource, token, controller.signal)
        return [resource.key, { items, error: '' }]
      } catch (error) {
        if (controller.signal.aborted) {
          return [resource.key, { items: [], error: '' }]
        }

        const message = error instanceof TypeError
          ? 'Could not reach the API. Check that the backend services are running.'
          : error instanceof Error
            ? error.message
            : 'Could not load this data.'
        return [resource.key, { items: [], error: message }]
      }
    })).then((entries) => {
      if (!controller.signal.aborted) {
        setCollections(Object.fromEntries(entries))
        setIsLoading(false)
      }
    })

    return () => controller.abort()
  }, [refreshKey, resources, token])

  const vehicles = collections.vehicles || { items: [], error: '' }
  const trips = collections.trips || { items: [], error: '' }
  const maintenance = collections.maintenance || { items: [], error: '' }
  const metricValue = (collection, count) => {
    if (isLoading) {
      return '…'
    }
    return collection.error ? '—' : count
  }
  const activeTrips = trips.items.filter((trip) =>
    ['ASSIGNED', 'IN_PROGRESS'].includes(String(trip.tripStatus).toUpperCase()),
  ).length
  const pendingTrips = trips.items.filter((trip) => trip.tripStatus === 'REQUESTED').length
  const openOrders = maintenance.items.filter((order) =>
    String(order.status).toUpperCase() !== 'COMPLETED',
  ).length
  const metrics = isCustomer
    ? [
        { label: 'Available vehicles', value: metricValue(vehicles, vehicles.items.length), note: 'Ready to request' },
        { label: 'My trip requests', value: metricValue(trips, trips.items.length), note: 'Submitted by you' },
        { label: 'Awaiting review', value: metricValue(trips, pendingTrips), note: 'Pending dispatcher approval' },
      ]
    : [
        { label: 'Total vehicles', value: metricValue(vehicles, vehicles.items.length), note: 'Registered in the fleet' },
        { label: 'Active trips', value: metricValue(trips, activeTrips), note: 'Assigned or in progress' },
        { label: 'New requests', value: metricValue(trips, pendingTrips), note: 'Waiting for acceptance' },
        { label: 'Open work orders', value: metricValue(maintenance, openOrders), note: 'Not marked completed' },
      ]
  const updateListedUser = (updatedUser) => {
    setCollections((current) => ({
      ...current,
      users: {
        ...current.users,
        items: (current.users?.items || []).map((user) =>
          user.id === updatedUser.id ? updatedUser : user,
        ),
      },
    }))
  }
  const removeListedUser = (deletedUserId) => {
    setCollections((current) => {
      const users = current.users || { items: [], error: '' }
      return {
        ...current,
        users: {
          ...users,
          items: users.items.filter((user) => user.id !== deletedUserId),
        },
      }
    })
  }
  const tripColumns = [
    ...(isDispatcher
      ? [{ label: 'Requester', render: (trip) => trip.requestedBy || 'Dispatcher' }]
      : []),
    {
      label: 'Route',
      render: (trip) => `${trip.origin || '—'} → ${trip.destination || '—'}`,
    },
    ...(!isCustomer
      ? [{ label: 'Driver', render: (trip) => trip.driverId || '—' }]
      : []),
    { label: 'Vehicle', render: (trip) => trip.vehicleId ?? '—' },
    { label: 'Status', render: (trip) => <StatusBadge value={trip.tripStatus} /> },
    ...(isDispatcher
      ? [{
          label: 'Action',
          render: (trip) => (
            <AcceptTripControl
              onAccepted={() => setRefreshKey((key) => key + 1)}
              token={token}
              trip={trip}
            />
          ),
        }]
      : []),
  ]

  return (
    <section className="fleet-dashboard" id="modules">
      <div className="dashboard-heading">
        <div>
          <p className="eyebrow"><span /> {isCustomer ? (role === 'USER' ? 'USER WORKSPACE' : 'CUSTOMER WORKSPACE') : 'DISPATCH WORKSPACE'}</p>
          <h1>{isCustomer ? 'Your trips and vehicles' : 'Operations overview'}</h1>
          <p>{isCustomer ? 'Browse available vehicles and request a trip.' : 'Review trip requests and monitor fleet activity.'}</p>
        </div>
        <button
          className="refresh-button"
          disabled={isLoading}
          onClick={() => setRefreshKey((key) => key + 1)}
          type="button"
        >
          <span aria-hidden="true">↻</span> Refresh data
        </button>
      </div>

      {isCustomer && (
        <CustomerTripRequest
          isLoading={isLoading}
          onCreated={() => setRefreshKey((key) => key + 1)}
          token={token}
          vehicles={vehicles}
        />
      )}

      <div className={`metric-grid${isCustomer ? ' metrics-customer' : ''}`}>
        {metrics.map((metric) => (
          <article className="metric-card" key={metric.label}>
            <span>{metric.label}</span>
            <strong>{metric.value}</strong>
            <small>{metric.note}</small>
          </article>
        ))}
      </div>

      <div className="data-grid">
        <DataPanel
          columns={[
            { label: 'Registration', render: (vehicle) => vehicle.registrationNumber || '—' },
            { label: 'Type', render: (vehicle) => vehicle.type || '—' },
            { label: 'Location', render: (vehicle) => vehicle.location || '—' },
            { label: 'Status', render: (vehicle) => <StatusBadge value={vehicle.status} /> },
          ]}
          error={vehicles.error}
          isLoading={isLoading}
          items={vehicles.items}
          title="Vehicles"
        />
        <DataPanel
          columns={tripColumns}
          error={trips.error}
          isLoading={isLoading}
          items={trips.items}
          title="Trips"
        />
        {!isCustomer && (
          <DataPanel
            columns={[
              { label: 'Issue', render: (order) => order.issue || '—' },
              { label: 'Vehicle', render: (order) => order.vehicleId ?? '—' },
              { label: 'Opened', render: (order) => formatDate(order.openedOn) },
              { label: 'Status', render: (order) => <StatusBadge value={order.status} /> },
            ]}
            error={maintenance.error}
            isLoading={isLoading}
            items={maintenance.items}
            title="Maintenance"
          />
        )}
        {isAdmin && (
          <DataPanel
            columns={[
              { label: 'Username', render: (user) => user.username },
              { label: 'Current role', render: (user) => <StatusBadge value={user.role} /> },
              {
                label: 'Change role',
                render: (user) => (
                  <AccountRoleControl
                    key={user.id}
                    onUpdated={updateListedUser}
                    token={token}
                    user={user}
                  />
                ),
              },
              {
                label: 'Delete account',
                render: (user) => (
                  <AccountDeleteControl
                    key={user.id}
                    currentUsername={currentUsername}
                    onDeleted={removeListedUser}
                    token={token}
                    user={user}
                  />
                ),
              },
            ]}
            error={collections.users?.error || ''}
            isLoading={isLoading}
            items={collections.users?.items || []}
            title="Accounts"
          />
        )}
      </div>
    </section>
  )
}

function HomePage({ session, onSignOut }) {
  return (
    <div className="app-shell">
      <header className="topbar">
        <Link className="brand" to="/" aria-label="LogiFleet home">
          <span className="brand-mark" aria-hidden="true">
            <span />
            <span />
            <span />
          </span>
          <span>LogiFleet</span>
        </Link>

        <nav className="top-nav" aria-label="Main navigation">
          <Link className="active" to="/">Overview</Link>
          <a href="/#modules">Operations</a>
        </nav>

        {session ? (
          <div className="account-controls">
            <span className="account-name">
              {session.username}<span className="account-role">{session.role}</span>
            </span>
            <button className="sign-out-button" onClick={onSignOut} type="button">
              Sign out
            </button>
          </div>
        ) : (
          <Link className="top-signin" to="/login">
            Sign in <span aria-hidden="true">↗</span>
          </Link>
        )}
      </header>

      <main>
        {session ? (
          <FleetDashboard
            currentUsername={session.username}
            role={session.role}
            token={session.token}
          />
        ) : (
          <>
            <section className="hero" id="overview">
              <div className="hero-copy">
                <p className="eyebrow"><span /> FLEET OPERATIONS PLATFORM</p>
                <h1>Keep every<br />mile <span>in motion.</span></h1>
                <p className="hero-description">
                  A clearer starting point for managing vehicles, trips, and
                  maintenance across your fleet.
                </p>
                <Link className="primary-link" to="/login">
                  Sign in to continue <span aria-hidden="true">↗</span>
                </Link>
              </div>

              <div className="hero-visual" aria-hidden="true">
                <div className="visual-orbit orbit-outer" />
                <div className="visual-orbit orbit-inner" />
                <div className="visual-route">
                  <span className="route-point point-start" />
                  <span className="route-point point-end" />
                </div>
                <div className="visual-card">
                  <span className="visual-card-label">LOGIFLEET / 01</span>
                  <span className="visual-card-title">Operations<br />start here.</span>
                  <span className="visual-card-footer">
                    <span className="status-dot" /> Ready to explore
                  </span>
                </div>
                <span className="visual-coordinate">12°58' N&nbsp; 77°35' E</span>
              </div>
            </section>

            <section className="modules-section" id="modules">
              <div className="section-heading">
                <div>
                  <p className="eyebrow">YOUR WORKSPACE</p>
                  <h2>Operations, at a glance.</h2>
                </div>
                <p className="section-note">
                  Choose a service area to get started.
                </p>
              </div>

              <div className="module-grid">
                {modules.map((module) => (
                  <article className="module-card" id={module.id} key={module.id}>
                    <div className="module-card-top">
                      <span className="module-number">{module.number}</span>
                      <span className="module-arrow" aria-hidden="true">↗</span>
                    </div>
                    <div>
                      <h3>{module.title}</h3>
                      <p>{module.description}</p>
                    </div>
                    <span className="module-label">{module.label}</span>
                  </article>
                ))}
              </div>
            </section>
          </>
        )}
      </main>

      <footer className="footer">
        <span>LOGIFLEET <span className="footer-separator">/</span> FLEET OPERATIONS</span>
        <span>Built for the road ahead.</span>
      </footer>
    </div>
  )
}

function LoginPage({ onLogin }) {
  const navigate = useNavigate()
  const [username, setUsername] = useState('')
  const [password, setPassword] = useState('')
  const [isSubmitting, setIsSubmitting] = useState(false)
  const [error, setError] = useState('')

  async function handleSubmit(event) {
    event.preventDefault()
    setError('')
    setIsSubmitting(true)

    const { data, error: requestError } = await requestAuth('/auth/login', {
      username: username.trim(),
      password,
    })
    if (requestError) {
      setError(requestError)
      setIsSubmitting(false)
      return
    }

    onLogin(data)
    setIsSubmitting(false)
    navigate('/', { replace: true })
  }

  return (
    <div className="login-shell">
      <header className="topbar login-topbar">
        <Link className="brand" to="/" aria-label="LogiFleet home">
          <span className="brand-mark" aria-hidden="true">
            <span />
            <span />
            <span />
          </span>
          <span>LogiFleet</span>
        </Link>
        <Link className="back-link" to="/">Back to overview</Link>
      </header>

      <main className="login-main">
        <section className="login-intro">
          <p className="eyebrow"><span /> LOGIFLEET WORKSPACE</p>
          <h1>Your fleet<br />is <span>waiting.</span></h1>
          <p className="hero-description">
            Sign in to continue to your fleet operations workspace.
          </p>
          <div className="login-aside">
            <span className="login-aside-mark" aria-hidden="true">LF</span>
            <span>One workspace.<br />Every mile in motion.</span>
          </div>
        </section>

        <section className="login-card" aria-labelledby="login-title">
          <div className="login-card-heading">
            <p className="eyebrow">ACCOUNT ACCESS</p>
            <h2 id="login-title">Welcome back</h2>
            <p>Enter your LogiFleet account details to sign in.</p>
          </div>

          <form className="login-form" onSubmit={handleSubmit}>
            <label htmlFor="username">Username</label>
            <input
              autoComplete="username"
              autoCapitalize="none"
              className="login-input"
              id="username"
              name="username"
              onChange={(event) => setUsername(event.target.value)}
              placeholder="Enter your username"
              required
              spellCheck="false"
              value={username}
            />

            <PasswordField
              autoComplete="current-password"
              id="password"
              label="Password"
              name="password"
              onChange={(event) => setPassword(event.target.value)}
              placeholder="Enter your password"
              value={password}
            />

            {error && <p className="login-error" id="login-error" role="alert">{error}</p>}

            <button
              className="login-submit"
              disabled={isSubmitting}
              type="submit"
            >
              {isSubmitting ? 'Signing in…' : 'Sign in'}
              {!isSubmitting && <span aria-hidden="true">↗</span>}
            </button>
          </form>

          <p className="login-footnote">
            Your account access is managed by your LogiFleet administrator.
          </p>
          <p className="account-switch">
            New to LogiFleet? <Link to="/register">Create an account</Link>
          </p>
        </section>
      </main>

      <footer className="footer login-footer">
        <span>LOGIFLEET <span className="footer-separator">/</span> FLEET OPERATIONS</span>
        <span>Secure workspace access</span>
      </footer>
    </div>
  )
}

function RegisterPage({ onLogin }) {
  const navigate = useNavigate()
  const [username, setUsername] = useState('')
  const [password, setPassword] = useState('')
  const [confirmPassword, setConfirmPassword] = useState('')
  const [isSubmitting, setIsSubmitting] = useState(false)
  const [error, setError] = useState('')

  async function handleSubmit(event) {
    event.preventDefault()
    setError('')

    if (password !== confirmPassword) {
      setError('Passwords do not match.')
      return
    }

    setIsSubmitting(true)
    const { data, error: requestError } = await requestAuth('/auth/register', {
      username: username.trim(),
      password,
    })
    if (requestError) {
      setError(requestError)
      setIsSubmitting(false)
      return
    }

    onLogin(data)
    setIsSubmitting(false)
    navigate('/', { replace: true })
  }

  return (
    <div className="login-shell">
      <header className="topbar login-topbar">
        <Link className="brand" to="/" aria-label="LogiFleet home">
          <span className="brand-mark" aria-hidden="true">
            <span />
            <span />
            <span />
          </span>
          <span>LogiFleet</span>
        </Link>
        <Link className="back-link" to="/login">Back to sign in</Link>
      </header>

      <main className="login-main">
        <section className="login-intro">
          <p className="eyebrow"><span /> LOGIFLEET WORKSPACE</p>
          <h1>Make every<br />mile <span>count.</span></h1>
          <p className="hero-description">
            Create an account to get started with your fleet operations workspace.
          </p>
          <div className="login-aside">
            <span className="login-aside-mark" aria-hidden="true">LF</span>
            <span>One workspace.<br />Every mile in motion.</span>
          </div>
        </section>

        <section className="login-card" aria-labelledby="register-title">
          <div className="login-card-heading">
            <p className="eyebrow">NEW ACCOUNT</p>
            <h2 id="register-title">Create your account</h2>
            <p>Choose a username and password to join LogiFleet.</p>
          </div>

          <form className="login-form" onSubmit={handleSubmit}>
            <label htmlFor="register-username">Username</label>
            <input
              autoComplete="username"
              autoCapitalize="none"
              className="login-input"
              id="register-username"
              name="username"
              onChange={(event) => setUsername(event.target.value)}
              placeholder="Choose a username"
              required
              spellCheck="false"
              value={username}
            />

            <PasswordField
              autoComplete="new-password"
              id="register-password"
              label="Password"
              name="password"
              onChange={(event) => setPassword(event.target.value)}
              placeholder="Create a password"
              value={password}
            />
            <PasswordField
              autoComplete="new-password"
              id="confirm-password"
              label="Confirm password"
              name="confirmPassword"
              onChange={(event) => setConfirmPassword(event.target.value)}
              placeholder="Re-enter your password"
              value={confirmPassword}
            />

            {error && <p className="login-error" id="register-error" role="alert">{error}</p>}

            <button
              className="login-submit"
              disabled={isSubmitting}
              type="submit"
            >
              {isSubmitting ? 'Creating account…' : 'Create account'}
              {!isSubmitting && <span aria-hidden="true">↗</span>}
            </button>
          </form>

          <p className="login-footnote">
            New accounts start as users and can request trips. An admin can change account roles.
          </p>
          <p className="account-switch">
            Already have an account? <Link to="/login">Sign in</Link>
          </p>
        </section>
      </main>

      <footer className="footer login-footer">
        <span>LOGIFLEET <span className="footer-separator">/</span> FLEET OPERATIONS</span>
        <span>Secure workspace access</span>
      </footer>
    </div>
  )
}

const sessionStorageKey = 'logifleet.session'

function readStoredSession() {
  const stored = sessionStorage.getItem(sessionStorageKey)
  if (!stored) {
    return null
  }

  try {
    const session = JSON.parse(stored)
    if (
      session
      && typeof session.token === 'string'
      && typeof session.username === 'string'
      && typeof session.role === 'string'
    ) {
      return session
    }
  } catch (error) {
    if (!(error instanceof SyntaxError)) {
      throw error
    }
  }

  sessionStorage.removeItem(sessionStorageKey)
  return null
}

function App() {
  const [session, setSession] = useState(readStoredSession)

  function handleLogin(nextSession) {
    sessionStorage.setItem(sessionStorageKey, JSON.stringify(nextSession))
    setSession(nextSession)
  }

  function handleSignOut() {
    sessionStorage.removeItem(sessionStorageKey)
    setSession(null)
  }

  return (
    <BrowserRouter>
      <Routes>
        <Route
          element={
            <HomePage
              onSignOut={handleSignOut}
              session={session}
            />
          }
          path="/"
        />
        <Route
          element={session ? <Navigate replace to="/" /> : <LoginPage onLogin={handleLogin} />}
          path="/login"
        />
        <Route
          element={session ? <Navigate replace to="/" /> : <RegisterPage onLogin={handleLogin} />}
          path="/register"
        />
        <Route element={<Navigate replace to="/" />} path="*" />
      </Routes>
    </BrowserRouter>
  )
}

export default App
