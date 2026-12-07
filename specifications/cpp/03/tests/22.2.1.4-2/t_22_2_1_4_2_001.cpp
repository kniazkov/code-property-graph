#include <cassert>
#include <locale>

int main() {
    std::codecvt<char, char, mbstate_t>::state_type s;
    (void)s;
    assert(true);
    return 0;
}
