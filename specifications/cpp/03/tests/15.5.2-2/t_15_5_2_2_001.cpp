#include <cassert>
#include <exception>

void h() { throw 1; }
void f() throw(int) { throw 2.0; }

int main() {
    std::set_unexpected(h);
    try { f(); } catch (int) { assert(true); }
    return 0;
}
