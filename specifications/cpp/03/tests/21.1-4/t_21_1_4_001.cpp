#include <cassert>
#include <string>

int main() {
    std::char_traits<wchar_t>::char_type w = L'a';
    assert(w == L'a');
    return 0;
}
