either<Outer, Int> /*<# either/Outer@ #>*/{
    either<Inner, Int> /*<# either/Inner@ #>*/{
        raise(Inner.Bad)/*<# ↑either/Inner #>*/
        raise(Outer.Bad)/*<# ↑either/Outer #>*/
    }
}
