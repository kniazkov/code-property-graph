#include <ios>
#include <sstream>

int main() {
    std::ostringstream os;
    std::streamsize p = os.precision();
    return (p > 0) ? 0 : 1;
}
