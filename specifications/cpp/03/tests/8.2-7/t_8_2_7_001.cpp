#include <cassert>

class C {};

void f(int(C)) {}
int g(C) { return 1; }

int main() {
    f(g);
    assert(g(C()) == 1);
    return 0;
}
