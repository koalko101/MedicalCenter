# Medical layer

`apps/trusted-app` is an internal API for enrolling doctors. It exposes no
public Kubernetes endpoint. `POST /api/v1/doctors` requires a Keycloak token
containing the `MEDICAL_ADMIN` realm role and the `trusted-app` audience. The
service uses one confidential Keycloak client (`trusted-app`) with the
client-credentials grant to create the account, assign the `DOCTOR` role, and
link its Keycloak subject to a doctor profile in the medical PostgreSQL database.

The Keycloak service account needs the `realm-management` client role
`manage-users`. Assign that role to the `trusted-app` service account in the
Keycloak Admin Console. Give the administrator who will enroll doctors the
`MEDICAL_ADMIN` realm role. Self-registration remains assigned only `USER`.
The temporary password submitted during enrollment is marked temporary in
Keycloak and is never stored in the medical database or included in the response.

After starting the stack, obtain an administrator access token from the
`clinic-frontend` client using the normal authorization-code login. Its access
token must have the `MEDICAL_ADMIN` role and `trusted-app` audience. The only
service credential held by trusted-app is its `trusted-app` client-credentials
account; no user or registrar can call the doctor-enrollment operation.

The API currently supports doctor enrollment only:

```zsh
curl -i http://localhost:8080/api/v1/doctors \
  -H "Authorization: Bearer $ACCESS_TOKEN" \
  -H 'Content-Type: application/json' \
  --data '{
    "username":"doctor.ivanov",
    "email":"doctor.ivanov@example.test",
    "firstName":"Ivan",
    "lastName":"Ivanov",
    "middleName":"Petrovich",
    "phone":"+375291234567",
    "specialization":"Cardiology",
    "licenseNumber":"BY-MD-0001",
    "temporaryPassword":"ChangeThisPassword123!"
  }'
```

For Docker Compose, use port `8083`; for minikube, reach the internal API through
an operator-controlled port-forward:

```zsh
kubectl port-forward -n med-center svc/trusted-app 8080:8080
```

The trusted-app Kubernetes Service is `ClusterIP` only. An authorized cluster
operator may reach it with `kubectl port-forward -n med-center svc/trusted-app
8080:8080`; only callers with the Keycloak `MEDICAL_ADMIN` role and the expected
token audience can enroll doctors. The admin role is granted by a Keycloak
administrator; it is not available through public self-registration.
