#include <cassert>

int main() {
    wchar_t letter = L'x';
    assert(letter == L'x');
    assert(sizeof(letter) == sizeof(wchar_t));
    return 0;
}
