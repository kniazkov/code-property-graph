#include <cassert>
#include <locale>

int main() {
    std::ctype_byname<char>* f = 0;
    assert(f == 0);
    return 0;
}
