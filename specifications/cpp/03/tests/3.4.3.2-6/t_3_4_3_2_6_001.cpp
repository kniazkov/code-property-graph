namespace A {
    namespace B {
        void f1(int);
    }
}

using namespace A;

void B::f1(int) { }

int main() {
    A::B::f1(0);
    return 0;
}
