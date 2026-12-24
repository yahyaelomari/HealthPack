# What setup.sh may do after the first start: write secrets, and say which service reads which. The root token could do
# anything, so it is only used until this policy exists, and then thrown away
path "healthpack/data/*" {
  capabilities = ["create", "read", "update", "patch"]
}
path "sys/policies/acl/healthpack-*" {
  capabilities = ["create", "update"]
}
path "auth/approle/role/*" {
  capabilities = ["create", "read", "update", "delete"]
}
