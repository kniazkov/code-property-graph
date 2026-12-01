#include <cassert>

int main() {
    assert(sizeof("a\n") == 3);
    assert(sizeof(L"a\n") == 3 * sizeof(wchar_t));
    assert(sizeof("a") == 2);
    assert(sizeof(L"a") == 2 * sizeof(wchar_t));
    return 0;
}
