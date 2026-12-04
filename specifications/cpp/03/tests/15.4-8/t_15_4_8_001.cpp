#include <cassert>

void f() throw(int) { throw 1; }

int main() {
    try { f(); } catch (int) { assert(true); }
    return 0;
}
