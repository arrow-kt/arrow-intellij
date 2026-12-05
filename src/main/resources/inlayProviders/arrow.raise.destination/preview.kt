fun process(id: UserId): Either<ApiError, User> = either {
    withError({ e: DbError -> ApiError.Db(e) }) {
        val row = db.find(id).bind()/*<# ↑withError #>*/
        if (row.banned) raise(ApiError.Banned)/*<# ↑either #>*/
        row.toUser()
    }
}
