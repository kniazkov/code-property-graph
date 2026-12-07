#include <cassert>
#include <locale>

int main() {
    std::moneypunct_byname<char>* p = 0;
    assert(p == 0);
    return 0;
}
