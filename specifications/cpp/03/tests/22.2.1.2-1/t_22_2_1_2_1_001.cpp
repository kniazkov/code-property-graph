#include <cassert>
#include <locale>

int main() {
    std::ctype_byname<char>* p = 0;
    assert(p == 0);
    return 0;
}
