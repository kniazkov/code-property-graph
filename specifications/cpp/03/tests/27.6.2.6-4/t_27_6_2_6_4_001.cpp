#include <sstream>

int main() {
    std::ostringstream os;
    std::ostream& r = os.put('a');
    return (&r == &os) ? 0 : 1;
}
