#include <cassert>
#include <string>

int main() {
    std::string s("abc");
    const char* p = s.c_str();
    assert(p[0] == 'a');
    s += "d";
    assert(s == "abcd");
    return 0;
}
