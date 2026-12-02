namespace A {
    namespace B {
        void f1(int);
    }
    using namespace B;
}

void A::f1(int) { }
