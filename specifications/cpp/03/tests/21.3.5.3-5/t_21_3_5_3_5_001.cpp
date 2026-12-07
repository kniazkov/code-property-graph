#include <cassert>
#include <string>

int main() {
    std::string s;
    std::string t("xxcdyy");
    std::string& r = s.assign(t, 2, 2);
    assert(&r == &s);
    assert(s == "cd");
    return 0;
}
