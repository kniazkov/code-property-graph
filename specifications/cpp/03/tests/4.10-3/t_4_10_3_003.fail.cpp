struct Base {};

struct Left : Base {};
struct Right : Base {};

struct Derived : Left, Right {};

int main() {
    Derived object;
    Derived* derived = &object;
    Base* base = derived;
    (void)base;
    return 0;
}
