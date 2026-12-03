class A {
    A(const A&);
    A& operator=(const A&);
public:
    A() {}
};

int main() {
    A a;
    A b = a;
    return 0;
}
