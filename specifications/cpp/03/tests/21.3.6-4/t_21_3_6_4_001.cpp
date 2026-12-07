#include <cassert>
#include <string>

int main() {
    std::string s("abc");
    const char* p = s.data();
    assert(p[2] == 'c');
    return 0;
}
