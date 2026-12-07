#include <cassert>
#include <deque>
#include <list>
#include <queue>
#include <stack>
#include <vector>

int main() {
    std::vector<int> v;
    std::list<int> l;
    std::deque<int> d;
    std::stack<int> s;
    std::queue<int> q;
    assert(v.empty() && l.empty() && d.empty() && s.empty() && q.empty());
    return 0;
}
