#include <cassert>
#include <string>

int main() {
    std::string s("abcabc");
    assert(s.rfind(std::string("zz")) == std::string::npos);
    return 0;
}
