#include <sstream>

int main() {
    std::ostringstream os("abcdef");
    std::ostream& r = os.seekp(std::streampos(1));
    return (&r == &os) ? 0 : 1;
}
