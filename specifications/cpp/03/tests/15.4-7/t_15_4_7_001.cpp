#include <cassert>

struct X { };
struct Z : X { };
void f() throw(X) { throw Z(); }

int main() {
    try { f(); } catch (X&) { assert(true); }
    return 0;
}
