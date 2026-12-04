#include <cassert>

const wchar_t* p = L"abc";

int main() {
    assert(p[0] == L'a');
    return 0;
}
