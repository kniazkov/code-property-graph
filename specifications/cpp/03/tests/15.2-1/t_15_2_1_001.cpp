int main() {
    int order[2] = {0, 0};
    int n = 0;
    struct A { int* o; int* n; A(int* oo, int* nn) : o(oo), n(nn) {} ~A() { o[(*n)++] = 1; } };
    struct B { int* o; int* n; B(int* oo, int* nn) : o(oo), n(nn) {} ~B() { o[(*n)++] = 2; } };
    try {
        A a(order, &n);
        B b(order, &n);
        throw 1;
    } catch (int) {}
    return (order[0] == 2 && order[1] == 1) ? 0 : 1;
}
