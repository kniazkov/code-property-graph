#include <cassert>
#include <locale>

int main() {
    std::codecvt_byname<char, char, mbstate_t>* p = 0;
    assert(p == 0);
    return 0;
}
