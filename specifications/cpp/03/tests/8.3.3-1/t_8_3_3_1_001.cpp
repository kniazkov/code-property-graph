#include <cassert>

struct X { int a; };

int main() {
    int X::* pmi = &X::a;
    X obj;
    obj.*pmi = 7;
    assert(obj.a == 7);
    return 0;
}
