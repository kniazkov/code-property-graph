#include <cassert>
#include <locale>

int main() {
    std::locale::id* p = &std::ctype<char>::id;
    assert(p != 0);
    return 0;
}
