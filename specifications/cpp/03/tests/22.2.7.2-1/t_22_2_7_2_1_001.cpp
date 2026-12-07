#include <cassert>
#include <locale>

int main() {
    std::messages_byname<char>* p = 0;
    assert(p == 0);
    return 0;
}
