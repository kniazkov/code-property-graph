struct A {
    template <class T> void f(T);
};
struct B : A {
    using A::f<int>;
};

int main() {
    return 0;
}
