struct B { virtual ~B() {} };
struct D : B {};
int main() {
    int which = 0;
    try { throw D(); }
    catch (B&) { which = 1; }
    catch (D&) { which = 2; }
    return (which == 1) ? 0 : 1;
}
