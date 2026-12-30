package app.bioenergetic.core

/** Session lengths offered to the user. A null [minutes] means every exercise in the book. */
enum class SessionLength(val minutes: Int?) {
    Quarter(15),
    Half(30),
    Hour(60),
    TwoHours(120),
    FullBook(null),
}
