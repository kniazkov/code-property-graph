struct Base {};

struct Derived : private Base {};

int main() {
    Derived object;
    Derived* derived = &object;
    Base* base = derived;
    (void)base;
    return 0;
}
