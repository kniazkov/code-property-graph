namespace N {
    int variable;
    struct Type {};
    enum Kind { first };
    template <typename T> struct Box {};
}

int function() { return 0; }

int main() {
    N::Type object;
    (void)object;
    return function();
}
