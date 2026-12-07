#include <cassert>
#include <string>

int main() {
    std::string s("abcabc");
    assert(s.rfind(std::string("bc")) == 4);
    return 0;
}
