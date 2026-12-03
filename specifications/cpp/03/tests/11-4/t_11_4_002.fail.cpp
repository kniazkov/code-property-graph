class A {
    class B { };
public:
    typedef B BB;
};

int main() {
    A::B y;
    (void)y;
    return 0;
}
