#include <cassert>

class A {
    int v;
    friend int get(const A&);
public:
    A() : v(5) {}
};

int get(const A& a) { return a.v; }

int main() {
    A a;
    assert(get(a) == 5);
    return 0;
}
