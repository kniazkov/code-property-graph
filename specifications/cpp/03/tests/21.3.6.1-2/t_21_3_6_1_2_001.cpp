#include <cassert>
#include <string>

int main() {
    std::string s("abcabc");
    assert(s.find(std::string("zz")) == std::string::npos);
    return 0;
}
