#include <cassert>

int main() {
    wchar_t a[3] = { L'a', L'b', L'c' };
    wchar_t* p = a;
    assert(p[0] == L'a');
    return 0;
}
