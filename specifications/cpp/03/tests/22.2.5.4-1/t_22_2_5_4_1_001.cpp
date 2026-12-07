#include <cassert>
#include <locale>

int main() {
    std::time_put_byname<char>* p = 0;
    assert(p == 0);
    return 0;
}
