#include <sstream>

int main() {
    std::ostringstream os;
    std::ostream& r = os.write("a", 1);
    return (&r == &os) ? 0 : 1;
}
