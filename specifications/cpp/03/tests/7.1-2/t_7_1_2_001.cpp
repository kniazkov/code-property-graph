#include <cassert>

typedef char* Pc;

void f(const Pc p) { *p = 'a'; }

int main() {
    char c = 'b';
    f(&c);
    assert(c == 'a');
    return 0;
}
