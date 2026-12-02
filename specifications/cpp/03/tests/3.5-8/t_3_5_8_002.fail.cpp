template <typename T>
struct Box { };

void f() {
    struct Local { int x; };
    Box<Local> b;
}
