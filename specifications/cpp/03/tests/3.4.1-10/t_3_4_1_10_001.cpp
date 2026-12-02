struct A {
    typedef int AT;
    void f1(AT);
};

struct B {
    typedef float BT;
    friend void A::f1(AT);
};

int main() {
    return 0;
}
