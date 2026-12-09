#include <ios>
#include <sstream>

int main() {
    std::ostringstream os;
    os.precision(3);
    return (os.precision() == 3) ? 0 : 1;
}
