context(users: Raise<UserError>, _: Raise<DbError>)
fun register(name: String) {
    ensure(name.isNotBlank())/*<# ↑users #>*/ { UserError.EmptyName }
    insertUser(name).bind()/*<# ↑<DbError> #>*/
}
