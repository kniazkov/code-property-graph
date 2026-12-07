#include <cassert>
#include <string>

int main() {
    std::string s("abc");
    const char* p = s.c_str();
    assert(p[1] == 'b');
    return 0;
}
