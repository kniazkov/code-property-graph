#include <ios>
#include <sstream>

int main() {
    std::ostringstream os;
    os.width(5);
    return (os.width() == 5) ? 0 : 1;
}
