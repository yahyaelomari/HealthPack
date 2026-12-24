# Vault for one server. docs/vault.md
ui            = false
api_addr      = "http://vault:8200"
cluster_addr  = "https://127.0.0.1:8201"
# Locking memory takes a right that this container doesn't get. vault.compose.yaml gives it no swap instead, so no
# secret is written to the disk that way
disable_mlock = true

storage "raft" {
  path    = "/vault/file"
  node_id = "vault"
}

# Only the network "inside" gets here, and it never leaves this server
listener "tcp" {
  address         = "0.0.0.0:8200"
  cluster_address = "127.0.0.1:8201"
  tls_disable     = true
}
