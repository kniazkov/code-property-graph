#include <cassert>
#include <string>

int main() {
    std::string s("abcabc");
    assert(s.rfind("bc", std::string::npos, 2) == 4);
    return 0;
}
