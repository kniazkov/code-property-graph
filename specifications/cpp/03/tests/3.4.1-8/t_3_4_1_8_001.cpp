class B { };

namespace M {
    namespace N {
        class X : public B {
        public:
            void f();
        };
    }
}

void M::N::X::f() {
    int local = 1;
    (void)local;
}

int main() {
    return 0;
}
